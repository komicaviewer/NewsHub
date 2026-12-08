package com.twkevinzhang.newshub.auth

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import com.twkevinzhang.extension_api.AuthState
import com.twkevinzhang.extension_api.model.WebPageRequest
import com.twkevinzhang.extension_api.AuthSpec
import com.twkevinzhang.extension_api.HostBrokerProvider
import com.twkevinzhang.extension_api.IHostBroker
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.SourceIdentity
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import com.twkevinzhang.newshub.auth.oauth.OAuthCredentialProvider
import com.twkevinzhang.newshub.auth.oauth.OAuth1CredentialProvider

private const val COOKIE_PREFS = "source_cookie_sessions"
private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "newshub.source.cookies.v1"

@Singleton
class SourceSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseClient: OkHttpClient,
    private val oauthCredentialProvider: OAuthCredentialProvider,
    private val oauth1CredentialProvider: OAuth1CredentialProvider,
) : HostBrokerProvider {
    private val sessions = mutableMapOf<String, SourceSession>()
    private val boardContexts = com.twkevinzhang.newshub.ui.boards.BoardCatalogContexts()
    val catalogContexts = boardContexts.states

    init {
        context.getSharedPreferences("board_catalog_recent_results", Context.MODE_PRIVATE).edit().clear().apply()
    }
    private val sourceIdentities = mutableMapOf<String, String>()
    private val brokers = mutableMapOf<String, SourceNetworkBroker>()
    private val mutableStates = MutableStateFlow<Map<String, AuthState>>(emptyMap())
    val states: StateFlow<Map<String, AuthState>> = mutableStates.asStateFlow()
    private val mutableAuthenticationRequiredNotice = MutableStateFlow<String?>(null)
    /**
     * A pending foreground notice. It is stateful so an authentication failure raised during
     * initial loading is not lost before the screen's Compose collector has started.
     */
    val authenticationRequiredNotice: StateFlow<String?> = mutableAuthenticationRequiredNotice.asStateFlow()

    override fun brokerFor(identity: SourceIdentity): IHostBroker {
        val storageKey = identity.storageKey()
        synchronized(sessions) {
            sourceIdentities[identity.sourceId] = storageKey
        }
        val sourceSession = session(identity.sourceId)
        boardContexts.activate(identity.sourceId, storageKey, stateFor(identity.sourceId) !in setOf(AuthState.SigningIn, AuthState.Expired))
        if (oauthCredentialProvider.hasCredential(identity) || oauth1CredentialProvider.hasCredential(identity)) {
            sourceSession.setState(AuthState.Unknown)
        }
        val broker = SourceNetworkBroker(
            baseClient,
            sourceSession.jar,
            oauthCredentialProvider,
            oauth1CredentialProvider,
            identity,
        )
        synchronized(brokers) {
            brokers.remove(storageKey)?.revoke()
            brokers[storageKey] = broker
        }
        return broker
    }

    /**
     * Builds the in-app WebView page for [request] issued by [sourceId]. Only HTTP(S) pages open;
     * this Source's own cookies are installed only for HTTPS pages, never over plain HTTP.
     */
    fun webPageGrant(sourceId: String, request: WebPageRequest): WebPageGrant =
        buildWebPageGrant(request) { url -> session(sourceId).jar.cookiesFor(url) }

    override fun revoke(identity: SourceIdentity) {
        val storageKey = identity.storageKey()
        boardContexts.remove(identity.sourceId)
        synchronized(brokers) {
            brokers.remove(storageKey)?.revoke()
        }
    }

    fun stateFor(sourceId: String): AuthState = states.value[sourceId] ?: AuthState.Unknown

    fun beginLogin(sourceId: String) {
        boardContexts.suspendContext(sourceId)
        invalidateSourceCapabilities(sourceId)
        session(sourceId).setState(AuthState.SigningIn)
    }

    fun markSignedIn(sourceId: String) = boardContexts.mutate(sourceId) {
        invalidateSourceCapabilities(sourceId)
        session(sourceId).setState(AuthState.SignedIn)
    }

    fun markSignedOut(sourceId: String) = boardContexts.mutate(sourceId) {
        session(sourceId).jar.clear()
        invalidateSourceCapabilities(sourceId)
        session(sourceId).setState(AuthState.SignedOut)
    }

    /**
     * [keepAnonymousCatalog] lets an optional-login Source browse its catalog anonymously again
     * (see [resumeAnonymousCatalogs]). Pass false when the catalog itself was refused, so a
     * Source whose catalog requires a session is not retried in a loop.
     */
    fun markExpired(sourceId: String, keepAnonymousCatalog: Boolean = true) {
        if (keepAnonymousCatalog) boardContexts.suspendForExpiredAuth(sourceId) else boardContexts.suspendContext(sourceId)
        invalidateSourceCapabilities(sourceId)
        session(sourceId).setState(AuthState.Expired)
    }

    /**
     * Called when a foreground request reaches a protected resource. The user explicitly starts
     * login later from Boards, so this only expires the source session and emits a notice.
     */
    fun notifyAuthenticationRequired(sourceId: String) {
        markExpired(sourceId)
        // Keep notifying on later foreground attempts: a previous snackbar may have expired
        // before the user could act on it.
        mutableAuthenticationRequiredNotice.value = sourceId
    }

    /** Clears a notice only when it is still for the source that the screen displayed. */
    fun consumeAuthenticationRequiredNotice(sourceId: String) {
        if (mutableAuthenticationRequiredNotice.value == sourceId) {
            mutableAuthenticationRequiredNotice.value = null
        }
    }

    /**
     * Imports only the exact origins declared by the source. CookieManager exposes name/value
     * pairs, so those cookies remain host-only and are never widened to a parent domain.
     */
    fun importWebViewCookies(sourceId: String, spec: AuthSpec.WebCookie) {
        boardContexts.suspendContext(sourceId)
        val jar = session(sourceId).jar
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val origins = spec.validCookieOrigins()
        require(origins.isNotEmpty()) { "Source has no authorized authentication origin" }
        val originHeaders = buildList {
            origins.forEach { url ->
                val raw = cookieManager.getCookie(url.toString()) ?: return@forEach
                add(url to raw)
            }
        }
        saveWebViewCookieBatch(originHeaders) { cookies ->
            jar.saveAllFromResponses(cookies)
        }
    }

    /** Clears only one source's OkHttp and WebView cookies. */
    fun logout(sourceId: String, spec: AuthSpec.WebCookie) = boardContexts.mutate(sourceId) {
        val jar = session(sourceId).jar
        val cookieManager = CookieManager.getInstance()
        val origins = spec.validCookieOrigins()
        require(origins.isNotEmpty()) { "Source has no authorized authentication origin" }
        origins.forEach { url ->
            val cookieNames = buildSet {
                addAll(jar.cookiesFor(url).map { it.name })
                cookieManager.getCookie(url.toString())
                    ?.split(';')
                    ?.mapTo(this) { it.substringBefore('=').trim() }
            }
            cookieNames.forEach { name ->
                cookieManager.setCookie(url.toString(), "$name=; Max-Age=0; Path=/")
                spec.cookieDomains
                    .filter { domain -> url.host == domain || url.host.endsWith(".$domain") }
                    .forEach { domain ->
                        cookieManager.setCookie(url.toString(), "$name=; Max-Age=0; Domain=$domain; Path=/")
                    }
            }
        }
        cookieManager.flush()
        jar.clear()
        invalidateSourceCapabilities(sourceId)
        session(sourceId).setState(AuthState.SignedOut)
    }

    fun invalidateCatalogContext(sourceId: String) { boardContexts.suspendContext(sourceId) }

    /**
     * An expired session on a Source that does not need login only loses the signed-in catalog:
     * the anonymous catalog stays browsable under a fresh generation, while the state remains
     * Expired so the user can sign in again.
     */
    fun resumeAnonymousCatalogs(sources: List<Source>) {
        sources.filterNot(Source::needsLogin).forEach { boardContexts.resumeAfterAuthExpiry(it.id) }
    }

    private fun session(sourceId: String): SourceSession = synchronized(sessions) {
        val storageKey = sourceIdentities[sourceId] ?: sourceId
        sessions.getOrPut(storageKey) { SourceSession(sourceId, storageKey) }
    }

    private inner class SourceSession(private val sourceId: String, storageKey: String) {
        val jar = SourceCookieJar(context, storageKey)
        private val mutableState = MutableStateFlow(if (jar.isEmpty()) AuthState.SignedOut else AuthState.Unknown)

        init {
            mutableStates.value = mutableStates.value + (sourceId to mutableState.value)
        }

        fun setState(state: AuthState) {
            mutableState.value = state
            mutableStates.value = mutableStates.value + (sourceId to state)
        }
    }

    private fun invalidateSourceCapabilities(sourceId: String) {
        val storageKey = synchronized(sessions) { sourceIdentities[sourceId] } ?: return
        synchronized(brokers) {
            brokers[storageKey]?.invalidateInFlight()
        }
    }
}

/** An in-app WebView page: the URL, its Referer, and the Source cookies to install for it. */
data class WebPageGrant(
    val url: String,
    val referer: String?,
    val cookies: List<Cookie>,
)

/** Rejects non-HTTP(S) schemes; asks for Source cookies only when the page is HTTPS. */
internal fun buildWebPageGrant(
    request: WebPageRequest,
    sourceCookies: (HttpUrl) -> List<Cookie>,
): WebPageGrant {
    val url = request.url.toHttpOrHttpsUrlOrNull()
        ?: throw IllegalArgumentException("Web page must be HTTP or HTTPS")
    val referer = request.referer?.let(::validateWebPageReferer)
    val cookies = if (url.isHttps) sourceCookies(url) else emptyList()
    return WebPageGrant(url.toString(), referer, cookies)
}

/** A Referer only names where the user came from; it carries no credentials or fragment. */
internal fun validateWebPageReferer(referer: String): String {
    val parsed = referer.toHttpsUrlOrNull() ?: throw IllegalArgumentException("Referer must be HTTPS")
    require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Referer userinfo is forbidden" }
    require(parsed.fragment == null) { "Referer fragment is forbidden" }
    return parsed.toString()
}

private fun SourceIdentity.storageKey(): String = sourceStorageKey(this)

internal fun sourceStorageKey(identity: SourceIdentity): String {
    val canonical = listOf(
        identity.repositoryDomainId,
        identity.packageName,
        identity.signerSha256.lowercase(Locale.ROOT),
        identity.sourceId,
    )
        .joinToString(separator = "\u0000", prefix = "newshub-source\u0000")
    return MessageDigest.getInstance("SHA-256")
        .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

private fun String.toHttpsUrlOrNull(): HttpUrl? = runCatching {
    toHttpUrl().takeIf { it.isHttps }
}.getOrNull()

private fun String.toHttpOrHttpsUrlOrNull(): HttpUrl? = runCatching { toHttpUrl() }.getOrNull()

private fun AuthSpec.WebCookie.validCookieOrigins(): Set<HttpUrl> {
    val normalizedAllowedHosts = allowedHosts.asSequence()
        .map { it.lowercase(Locale.ROOT) }
        .toHashSet()

    return cookieOrigins.mapNotNullTo(linkedSetOf()) { origin ->
        val url = origin.toHttpsUrlOrNull() ?: return@mapNotNullTo null
        url.takeIf { it.host.lowercase(Locale.ROOT) in normalizedAllowedHosts }
            ?.let { runCatching { validateAuthUrl(it.toString()) }.getOrNull() }
    }
}

/** Auth hosts come from the runtime-validated [AuthSpec.WebCookie]; this rechecks transport safety. */
internal fun validateAuthUrl(url: String): HttpUrl {
    val parsed = url.toHttpsUrlOrNull() ?: throw IllegalArgumentException("Authentication URL must be HTTPS")
    require(parsed.port == 443) { "Authentication URL uses a non-default port" }
    require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Authentication URL userinfo is forbidden" }
    require(!parsed.host.matches(Regex("[0-9.]+")) && ':' !in parsed.host) { "Authentication IP is forbidden" }
    return parsed
}

/**
 * Parses cookies from every approved WebView origin before saving one persistence batch.
 * The URL supplied to [Cookie.parse] makes cookies without a Domain attribute host-only.
 */
internal fun saveWebViewCookieBatch(
    originHeaders: Iterable<Pair<HttpUrl, String>>,
    saveBatch: (List<Cookie>) -> Unit,
) {
    val cookies = originHeaders.flatMap { (url, raw) ->
        raw.split(';').mapNotNull { Cookie.parse(url, it.trim()) }
    }
    if (cookies.isNotEmpty()) saveBatch(cookies)
}

/** Applies an RFC cookie-identity merge without persisting; useful for batching and unit tests. */
internal fun mergeCookieBatch(
    existingCookies: List<Cookie>,
    incomingCookies: Iterable<Cookie>,
    now: Long = System.currentTimeMillis(),
): List<Cookie> {
    val mergedCookies = existingCookies.toMutableList()
    incomingCookies.forEach { incoming ->
        // RFC cookie identity includes path. Do not collapse same-name cookies from paths.
        mergedCookies.removeAll {
            it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path
        }
        if (incoming.expiresAt >= now) mergedCookies += incoming
    }
    return mergedCookies
}

/** Cookie jar isolated by source id. Android 23+ cookies are AES-GCM encrypted at rest. */
internal class SourceCookieJar(context: Context, private val sourceId: String) : CookieJar {
    private data class StoredCookie(
        val name: String, val value: String, val domain: String, val path: String,
        val secure: Boolean, val httpOnly: Boolean, val hostOnly: Boolean, val expiresAt: Long,
    )

    private val prefs = context.getSharedPreferences(COOKIE_PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val cookies = mutableListOf<Cookie>()

    init { load() }

    override fun saveFromResponse(url: HttpUrl, newCookies: List<Cookie>) = saveAllFromResponses(newCookies)

    /** Merges cookies collected from several WebView origins and persists exactly once. */
    fun saveAllFromResponses(newCookies: Iterable<Cookie>) = synchronized(cookies) {
        val mergedCookies = mergeCookieBatch(cookies, newCookies)
        cookies.clear()
        cookies += mergedCookies
        persist()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookies) {
        val now = System.currentTimeMillis()
        val expired = cookies.removeAll { it.expiresAt != Long.MAX_VALUE && it.expiresAt <= now }
        if (expired) persist()
        cookies.filter { it.matches(url) }
    }

    fun cookiesFor(url: HttpUrl): List<Cookie> = loadForRequest(url)
    fun isEmpty(): Boolean = synchronized(cookies) { cookies.isEmpty() }
    fun clear() = synchronized(cookies) { cookies.clear(); persist() }

    private fun load() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val encrypted = prefs.getString(sourceId, null) ?: return
        val json = runCatching { decrypt(encrypted) }.getOrNull() ?: return
        val type = object : TypeToken<List<StoredCookie>>() {}.type
        val now = System.currentTimeMillis()
        val loaded: List<StoredCookie> = gson.fromJson(json, type) ?: emptyList()
        cookies += loaded.filter { it.expiresAt == Long.MAX_VALUE || it.expiresAt > now }.mapNotNull { it.toCookie() }
    }

    private fun persist() {
        // API 21/22 intentionally keeps login material memory-only: no plaintext fallback.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val stored = cookies.map { it.toStored() }
        val encrypted = runCatching { encrypt(gson.toJson(stored)) }.getOrNull() ?: return
        prefs.edit().putString(sourceId, encrypted).apply()
    }

    private fun StoredCookie.toCookie(): Cookie? = runCatching {
        Cookie.Builder().name(name).value(value).apply {
            if (hostOnly) hostOnlyDomain(domain) else domain(domain)
            path(path)
            if (secure) secure()
            if (httpOnly) httpOnly()
            if (expiresAt != Long.MAX_VALUE) expiresAt(expiresAt)
        }.build()
    }.getOrNull()

    private fun Cookie.toStored() = StoredCookie(name, value, domain, path, secure, httpOnly, hostOnly, expiresAt)

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val all = Base64.decode(value, Base64.NO_WRAP)
        require(all.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, all.copyOfRange(0, 12)))
        return String(cipher.doFinal(all.copyOfRange(12, all.size)), StandardCharsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }
}
