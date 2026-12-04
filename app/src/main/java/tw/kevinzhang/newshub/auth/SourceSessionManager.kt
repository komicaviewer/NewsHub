package tw.kevinzhang.newshub.auth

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
import tw.kevinzhang.extension_api.AuthState
import tw.kevinzhang.extension_api.AuthSpec
import tw.kevinzhang.extension_api.HostBrokerProvider
import tw.kevinzhang.extension_api.HostResourceProvider
import tw.kevinzhang.extension_api.IHostBroker
import tw.kevinzhang.extension_api.SourceIdentity
import tw.kevinzhang.extension_api.SourceNetworkPolicy
import tw.kevinzhang.extension_api.ResourceHandle
import tw.kevinzhang.extension_api.ResourcePayload
import tw.kevinzhang.extension_api.ResourceRange
import tw.kevinzhang.extension_api.ExternalLinkHandle
import tw.kevinzhang.extension_api.NamedHostCapabilities
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import tw.kevinzhang.newshub.auth.oauth.OAuthCredentialProvider
import tw.kevinzhang.newshub.auth.oauth.OAuth1CredentialProvider

private const val COOKIE_PREFS = "source_cookie_sessions"
private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "newshub.source.cookies.v1"
private const val MAX_RESOURCE_HANDLES_PER_SOURCE = 4_096
private const val MAX_LINK_HANDLES_PER_SOURCE = 1_024

@Singleton
class SourceSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseClient: OkHttpClient,
    private val oauthCredentialProvider: OAuthCredentialProvider,
    private val oauth1CredentialProvider: OAuth1CredentialProvider,
) : HostBrokerProvider, HostResourceProvider, ResourceCacheKeyProvider {
    private val sessions = mutableMapOf<String, SourceSession>()
    private val boardContexts = tw.kevinzhang.newshub.ui.boards.BoardCatalogContexts()
    val catalogContexts = boardContexts.states

    init {
        context.getSharedPreferences("board_catalog_recent_results", Context.MODE_PRIVATE).edit().clear().apply()
    }
    private val sourceIdentities = mutableMapOf<String, String>()
    private val resourceGenerations = mutableMapOf<String, Long>()
    private val resourceBrokers = mutableMapOf<String, SourceNetworkBroker>()
    private val sourcePolicies = mutableMapOf<String, SourceNetworkPolicy>()
    private val resources = mutableMapOf<String, ResourceBinding>()
    private val externalLinks = mutableMapOf<String, ExternalLinkBinding>()
    private val webPages = mutableMapOf<String, WebPageBinding>()
    private val mutableStates = MutableStateFlow<Map<String, AuthState>>(emptyMap())
    val states: StateFlow<Map<String, AuthState>> = mutableStates.asStateFlow()
    private val mutableAuthenticationRequiredNotice = MutableStateFlow<String?>(null)
    /**
     * A pending foreground notice. It is stateful so an authentication failure raised during
     * initial loading is not lost before the screen's Compose collector has started.
     */
    val authenticationRequiredNotice: StateFlow<String?> = mutableAuthenticationRequiredNotice.asStateFlow()

    override fun brokerFor(identity: SourceIdentity, policy: SourceNetworkPolicy): IHostBroker {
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
            policy,
        )
        synchronized(resources) {
            resourceBrokers.remove(storageKey)?.revoke()
            val generation = (resourceGenerations[storageKey] ?: 0L) + 1L
            resourceGenerations[storageKey] = generation
            resourceBrokers[storageKey] = broker
            sourcePolicies[storageKey] = policy
            resources.entries.removeAll { it.value.storageKey == storageKey }
            externalLinks.entries.removeAll { it.value.storageKey == storageKey }
            webPages.entries.removeAll { it.value.storageKey == storageKey }
        }
        return broker
    }

    override fun issueResource(
        identity: SourceIdentity,
        policy: SourceNetworkPolicy,
        untrustedUrl: String,
    ): ResourceHandle {
        require(NamedHostCapabilities.RESOURCE_READ in policy.namedCapabilities) {
            "Resource capability is not authorized"
        }
        validateResourceUrl(untrustedUrl, policy)
        val storageKey = identity.storageKey()
        return synchronized(resources) {
            val generation = requireNotNull(resourceGenerations[storageKey]) { "Source session is not active" }
            require(resourceBrokers.containsKey(storageKey)) { "Source broker is not active" }
            require(resources.values.count { it.storageKey == storageKey } < MAX_RESOURCE_HANDLES_PER_SOURCE) {
                "Source issued too many resource handles"
            }
            val tokenBytes = ByteArray(32).also(SecureRandom()::nextBytes)
            val token = Base64.encodeToString(tokenBytes, Base64.NO_WRAP or Base64.URL_SAFE).trimEnd('=')
            val handle = ResourceHandle(storageKey.take(16), generation, token)
            resources[token] = ResourceBinding(storageKey, generation, untrustedUrl)
            handle
        }
    }

    override suspend fun openResource(handle: ResourceHandle): ResourcePayload {
        val (binding, broker) = synchronized(resources) {
            val binding = requireNotNull(resources[handle.token]) { "Unknown resource handle" }
            require(binding.storageKey.take(16) == handle.sourceSession) { "Resource source mismatch" }
            require(binding.generation == handle.generation) { "Stale resource handle" }
            require(resourceGenerations[binding.storageKey] == handle.generation) { "Revoked resource handle" }
            binding to requireNotNull(resourceBrokers[binding.storageKey]) { "Source broker is unavailable" }
        }
        val payload = broker.fetchResource(binding.url)
        ensureResourceCurrent(handle, binding)
        return payload
    }

    override fun resourceCacheKey(handle: ResourceHandle): String? {
        val binding = runCatching { resolveResource(handle).first }.getOrNull() ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${binding.storageKey}\n${binding.url}".toByteArray(StandardCharsets.UTF_8))
        return "resource:" + digest.joinToString("") { "%02x".format(it) }
    }

    override suspend fun openResourceRange(
        handle: ResourceHandle,
        offset: Long,
        length: Int,
    ): ResourceRange {
        val (binding, broker) = resolveResource(handle)
        val range = broker.fetchResourceRange(binding.url, offset, length)
        ensureResourceCurrent(handle, binding)
        return range
    }

    override fun issueExternalLink(
        identity: SourceIdentity,
        policy: SourceNetworkPolicy,
        untrustedUrl: String,
    ): ExternalLinkHandle {
        require(NamedHostCapabilities.EXTERNAL_LINK in policy.namedCapabilities) {
            "External link capability is not authorized"
        }
        val url = validateExternalLink(untrustedUrl, policy)
        val webViewAllowed = isExternalLinkWebViewAllowed(url, policy)
        val storageKey = identity.storageKey()
        return synchronized(resources) {
            val generation = requireNotNull(resourceGenerations[storageKey]) { "Source session is not active" }
            require(resourceBrokers.containsKey(storageKey)) { "Source broker is not active" }
            require(externalLinks.values.count { it.storageKey == storageKey } < MAX_LINK_HANDLES_PER_SOURCE) {
                "Source issued too many external link handles"
            }
            val token = secureCapabilityToken()
            val handle = ExternalLinkHandle(storageKey.take(16), generation, token)
            externalLinks[token] = ExternalLinkBinding(storageKey, generation, url.toString(), webViewAllowed)
            handle
        }
    }

    override fun consumeExternalLink(handle: ExternalLinkHandle): String = synchronized(resources) {
        val binding = currentExternalLink(handle)
        externalLinks.remove(handle.token)
        binding.url
    }

    /** Reads a link without consuming it, so the user can see where it leads before choosing. */
    fun peekExternalLink(handle: ExternalLinkHandle): ExternalLinkPreview = synchronized(resources) {
        val binding = currentExternalLink(handle)
        ExternalLinkPreview(binding.url, binding.webViewAllowed)
    }

    /** Consumes a link for the in-app WebView: only signed external hosts, and never Source cookies. */
    fun consumeExternalLinkForWebView(handle: ExternalLinkHandle): WebPageGrant = synchronized(resources) {
        val binding = currentExternalLink(handle)
        require(binding.webViewAllowed) { "External link host is not authorized for WebView" }
        externalLinks.remove(handle.token)
        WebPageGrant(binding.url, referer = null, cookies = emptyList())
    }

    private fun currentExternalLink(handle: ExternalLinkHandle): ExternalLinkBinding {
        val binding = requireNotNull(externalLinks[handle.token]) { "Unknown external link handle" }
        require(binding.storageKey.take(16) == handle.sourceSession) { "External link source mismatch" }
        require(binding.generation == handle.generation) { "Stale external link handle" }
        require(resourceGenerations[binding.storageKey] == handle.generation) { "Revoked external link handle" }
        require(resourceBrokers.containsKey(binding.storageKey)) { "Source broker is unavailable" }
        return binding
    }

    override fun issueWebPage(
        identity: SourceIdentity,
        policy: SourceNetworkPolicy,
        untrustedUrl: String,
        untrustedReferer: String?,
    ): ExternalLinkHandle {
        val url = validateWebPageUrl(untrustedUrl, policy)
        val referer = untrustedReferer?.let(::validateWebPageReferer)
        val storageKey = identity.storageKey()
        return synchronized(resources) {
            val generation = requireNotNull(resourceGenerations[storageKey]) { "Source session is not active" }
            require(resourceBrokers.containsKey(storageKey)) { "Source broker is not active" }
            require(webPages.values.count { it.storageKey == storageKey } < MAX_LINK_HANDLES_PER_SOURCE) {
                "Source issued too many web page handles"
            }
            val token = secureCapabilityToken()
            webPages[token] = WebPageBinding(storageKey, generation, url, referer, policy)
            ExternalLinkHandle(storageKey.take(16), generation, token)
        }
    }

    /**
     * Consumes a single-use web page handle. Cookies come only from the issuing Source's jar and
     * only when its signed policy marks the page's host and path as credentialed.
     */
    fun consumeWebPage(handle: ExternalLinkHandle): WebPageGrant {
        val binding = synchronized(resources) {
            val binding = requireNotNull(webPages[handle.token]) { "Unknown web page handle" }
            require(binding.storageKey.take(16) == handle.sourceSession) { "Web page source mismatch" }
            require(binding.generation == handle.generation) { "Stale web page handle" }
            require(resourceGenerations[binding.storageKey] == handle.generation) { "Revoked web page handle" }
            require(resourceBrokers.containsKey(binding.storageKey)) { "Source broker is unavailable" }
            webPages.remove(handle.token)
            binding
        }
        val cookies = if (binding.url.isHttps && binding.policy.isCredentialedRequest(binding.url)) {
            synchronized(sessions) { sessions[binding.storageKey] }?.jar?.cookiesFor(binding.url).orEmpty()
        } else {
            emptyList()
        }
        return WebPageGrant(binding.url.toString(), binding.referer, cookies)
    }

    override fun revoke(identity: SourceIdentity) {
        val storageKey = identity.storageKey()
        boardContexts.remove(identity.sourceId)
        synchronized(resources) {
            resourceBrokers.remove(storageKey)?.revoke()
            sourcePolicies.remove(storageKey)
            rotateHandles(storageKey)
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

    fun markExpired(sourceId: String) {
        boardContexts.suspendContext(sourceId)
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
        val policy = activePolicyForSource(sourceId)
        val jar = session(sourceId).jar
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val origins = spec.validCookieOrigins(policy)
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
        val policy = activePolicyForSource(sourceId)
        val jar = session(sourceId).jar
        val cookieManager = CookieManager.getInstance()
        val origins = spec.validCookieOrigins(policy)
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

    private fun session(sourceId: String): SourceSession = synchronized(sessions) {
        val storageKey = sourceIdentities[sourceId] ?: sourceId
        sessions.getOrPut(storageKey) { SourceSession(sourceId, storageKey) }
    }

    private fun activePolicyForSource(sourceId: String): SourceNetworkPolicy {
        val storageKey = synchronized(sessions) {
            requireNotNull(sourceIdentities[sourceId]) { "Source identity is not active" }
        }
        return synchronized(resources) {
            requireNotNull(sourcePolicies[storageKey]) { "Source authentication policy is not active" }
        }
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

    private data class ResourceBinding(
        val storageKey: String,
        val generation: Long,
        val url: String,
    )

    private data class WebPageBinding(
        val storageKey: String,
        val generation: Long,
        val url: HttpUrl,
        val referer: String?,
        val policy: SourceNetworkPolicy,
    )

    private data class ExternalLinkBinding(
        val storageKey: String,
        val generation: Long,
        val url: String,
        val webViewAllowed: Boolean,
    )

    private fun resolveResource(handle: ResourceHandle): Pair<ResourceBinding, SourceNetworkBroker> =
        synchronized(resources) {
            val binding = requireNotNull(resources[handle.token]) { "Unknown resource handle" }
            require(binding.storageKey.take(16) == handle.sourceSession) { "Resource source mismatch" }
            require(binding.generation == handle.generation) { "Stale resource handle" }
            require(resourceGenerations[binding.storageKey] == handle.generation) { "Revoked resource handle" }
            binding to requireNotNull(resourceBrokers[binding.storageKey]) { "Source broker is unavailable" }
        }

    private fun ensureResourceCurrent(handle: ResourceHandle, binding: ResourceBinding) = synchronized(resources) {
        require(resourceGenerations[binding.storageKey] == handle.generation) { "Resource was revoked during read" }
        require(resources[handle.token] == binding) { "Resource was revoked during read" }
    }

    private fun rotateHandles(storageKey: String) {
        resourceGenerations[storageKey] = (resourceGenerations[storageKey] ?: 0L) + 1L
        resources.entries.removeAll { it.value.storageKey == storageKey }
        externalLinks.entries.removeAll { it.value.storageKey == storageKey }
        webPages.entries.removeAll { it.value.storageKey == storageKey }
    }

    private fun invalidateSourceCapabilities(sourceId: String) {
        val storageKey = synchronized(sessions) { sourceIdentities[sourceId] } ?: return
        synchronized(resources) {
            resourceBrokers[storageKey]?.invalidateInFlight()
            rotateHandles(storageKey)
        }
    }

    private fun secureCapabilityToken(): String {
        val tokenBytes = ByteArray(32).also(SecureRandom()::nextBytes)
        return Base64.encodeToString(tokenBytes, Base64.NO_WRAP or Base64.URL_SAFE).trimEnd('=')
    }
}

/**
 * Any http(s) link may go to the user's browser, which is the user's own choice of destination.
 * Other schemes (intent:, javascript:, file:, market: ...) are rejected because they would let an
 * untrusted Source launch apps or run code instead of opening a page.
 */
internal fun validateExternalLink(url: String, policy: SourceNetworkPolicy): HttpUrl {
    require(NamedHostCapabilities.EXTERNAL_LINK in policy.namedCapabilities) {
        "External link capability is not authorized"
    }
    return url.toHttpOrHttpsUrlOrNull() ?: throw IllegalArgumentException("External link must be HTTP or HTTPS")
}

/** The in-app WebView opens only the Source's signed external hosts. */
internal fun isExternalLinkWebViewAllowed(url: HttpUrl, policy: SourceNetworkPolicy): Boolean =
    url.port == HttpUrl.defaultPort(url.scheme) &&
        url.username.isEmpty() && url.password.isEmpty() &&
        url.host.lowercase(Locale.ROOT) in policy.externalExactHosts &&
        !url.host.matches(Regex("[0-9.]+")) && ':' !in url.host

/** What the link chooser shows before the user commits to a destination. */
data class ExternalLinkPreview(
    val url: String,
    val webViewAllowed: Boolean,
)

/** A consumed in-app WebView page: the URL, its Referer, and the Source cookies to install for it. */
data class WebPageGrant(
    val url: String,
    val referer: String?,
    val cookies: List<Cookie>,
)

/** In-app pages may also use request hosts, because they are opened with the Source's own session. */
internal fun validateWebPageUrl(url: String, policy: SourceNetworkPolicy): HttpUrl {
    require(NamedHostCapabilities.EXTERNAL_LINK in policy.namedCapabilities) {
        "External link capability is not authorized"
    }
    val parsed = url.toHttpOrHttpsUrlOrNull() ?: throw IllegalArgumentException("Web page must be HTTP or HTTPS")
    require(parsed.port == HttpUrl.defaultPort(parsed.scheme)) { "Web page uses a non-default port" }
    require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Web page userinfo is forbidden" }
    val host = parsed.host.lowercase(Locale.ROOT)
    require(host in policy.externalExactHosts || host in policy.exactHosts) { "Web page host is not authorized" }
    require(!host.matches(Regex("[0-9.]+")) && ':' !in host) { "Web page IP is forbidden" }
    return parsed
}

/** A Referer only names where the user came from; it carries no credentials or fragment. */
internal fun validateWebPageReferer(referer: String): String {
    val parsed = referer.toHttpsUrlOrNull() ?: throw IllegalArgumentException("Referer must be HTTPS")
    require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Referer userinfo is forbidden" }
    require(parsed.fragment == null) { "Referer fragment is forbidden" }
    return parsed.toString()
}

internal fun SourceNetworkPolicy.isCredentialedRequest(url: HttpUrl): Boolean {
    val host = url.host.lowercase(Locale.ROOT)
    return requestRules.any { rule ->
        rule.operation.credentialed &&
            host in rule.exactHosts &&
            rule.operation.pathPrefixes.any(url.encodedPath::startsWith)
    }
}

internal fun validateResourceUrl(url: String, policy: SourceNetworkPolicy): HttpUrl {
    return authorizeResourceRequest(url, policy).url
}

internal data class AuthorizedResourceRequest(
    val url: HttpUrl,
    val credentialed: Boolean,
    val userAgent: String?,
)

/** Resolves one signed resource rule; legacy policies deliberately remain cookieless. */
internal fun authorizeResourceRequest(url: String, policy: SourceNetworkPolicy): AuthorizedResourceRequest {
    require(NamedHostCapabilities.RESOURCE_READ in policy.namedCapabilities) {
        "Resource capability is not authorized"
    }
    val parsed = url.toHttpsUrlOrNull() ?: throw IllegalArgumentException("Resource URL must be HTTPS")
    require(parsed.port == 443) { "Resource URL uses a non-default port" }
    require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Resource URL userinfo is forbidden" }
    require(parsed.host.lowercase(Locale.ROOT) in policy.resourceExactHosts) {
        "Resource host is not authorized"
    }
    require(!parsed.host.matches(Regex("[0-9.]+")) && ':' !in parsed.host) { "Resource IP is forbidden" }
    if (policy.policyVersion < 3) {
        return AuthorizedResourceRequest(parsed, credentialed = false, userAgent = null)
    }
    val rules = policy.resourceRules.filter { rule ->
        parsed.host.lowercase(Locale.ROOT) in rule.exactHosts &&
            (parsed.encodedPath in rule.exactPaths || rule.pathPrefixes.any(parsed.encodedPath::startsWith))
    }
    require(rules.size == 1) { "Resource host has ambiguous credential authority" }
    val rule = rules.single()
    require(!rule.credentialed || rule.userAgent != null) {
        "Credentialed resource omitted its exact User-Agent"
    }
    require(rule.credentialed || rule.userAgent == null) {
        "Public resource cannot inject a session User-Agent"
    }
    return AuthorizedResourceRequest(parsed, rule.credentialed, rule.userAgent)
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

private fun AuthSpec.WebCookie.validCookieOrigins(policy: SourceNetworkPolicy): Set<HttpUrl> {
    val normalizedAllowedHosts = allowedHosts.asSequence()
        .map { it.lowercase(Locale.ROOT) }
        .toHashSet()

    return cookieOrigins.mapNotNullTo(linkedSetOf()) { origin ->
        val url = origin.toHttpsUrlOrNull() ?: return@mapNotNullTo null
        url.takeIf { it.host.lowercase(Locale.ROOT) in normalizedAllowedHosts }
            ?.let { runCatching { validateAuthUrl(it.toString(), policy) }.getOrNull() }
    }
}

internal fun validateAuthUrl(url: String, policy: SourceNetworkPolicy): HttpUrl {
    val parsed = url.toHttpsUrlOrNull() ?: throw IllegalArgumentException("Authentication URL must be HTTPS")
    require(parsed.port == 443) { "Authentication URL uses a non-default port" }
    require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Authentication URL userinfo is forbidden" }
    require(parsed.host.lowercase(Locale.ROOT) in policy.authExactHosts) {
        "Authentication host is not authorized"
    }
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
