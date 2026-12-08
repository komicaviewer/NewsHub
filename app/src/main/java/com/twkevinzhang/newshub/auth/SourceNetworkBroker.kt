package com.twkevinzhang.newshub.auth

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import com.twkevinzhang.extension_api.ExtensionProtocol
import com.twkevinzhang.extension_api.ExtensionWireJson
import com.twkevinzhang.extension_api.IHostBroker
import com.twkevinzhang.extension_api.IHostBrokerCallback
import com.twkevinzhang.extension_api.PipePayload
import com.twkevinzhang.extension_api.SourceIdentity
import com.twkevinzhang.extension_api.SourceFailure
import com.twkevinzhang.extension_api.SourceFailureCode
import com.twkevinzhang.extension_api.SourceFailureException
import com.twkevinzhang.extension_api.SourceFailures
import com.twkevinzhang.extension_api.SourceFailureWire
import com.twkevinzhang.extension_api.SourceNetworkRequest
import com.twkevinzhang.extension_api.SourceNetworkResponse
import com.twkevinzhang.extension_api.EynyChallengeProof
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import com.twkevinzhang.newshub.BuildConfig
import com.twkevinzhang.newshub.auth.oauth.OAuthCredentialProvider
import com.twkevinzhang.newshub.auth.oauth.OAuth1CredentialProvider

private val FORBIDDEN_EXTENSION_HEADERS = setOf(
    "authorization",
    "cookie",
    "set-cookie",
    "host",
    "proxy-authorization",
    "proxy-connection",
    "connection",
    "transfer-encoding",
    "content-length",
    "te",
    "trailer",
    "upgrade",
)

private const val PTT_PACKAGE = "com.twkevinzhang.newshub.extension.ptt"
private const val PTT_SOURCE = "com.twkevinzhang.newshub.extension.ptt"
private const val EYNY_PACKAGE = "com.twkevinzhang.newshub.extension.eyny"
private const val EYNY_SOURCE = "com.twkevinzhang.eyny"
private const val EYNY_COOKIE_DOMAIN = "eyny.com"
private const val PTT_CONSENT_HOST = "www.ptt.cc"
private const val EYNY_PROOF_TTL_MILLIS = 24L * 60L * 60L * 1_000L
private const val MAX_PENDING_BROKER_REQUESTS = 8
internal const val MAX_SOURCE_REDIRECTS = 5

/**
 * Source-scoped Binder capability. The immutable identity never comes from IPC. Requests may reach
 * any public HTTPS host; this Source's own cookie jar and OAuth providers scope credentials.
 */
internal class SourceNetworkBroker(
    private val baseClient: OkHttpClient,
    private val cookieJar: CookieJar,
    private val oauthCredentialProvider: OAuthCredentialProvider,
    private val oauth1CredentialProvider: OAuth1CredentialProvider,
    private val identity: SourceIdentity,
) : IHostBroker.Stub() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val calls = ConcurrentHashMap<Long, Call>()
    private val concurrency = Semaphore(2)
    private val active = AtomicBoolean(true)
    private val pendingRequests = AtomicInteger()

    override fun execute(
        requestId: Long,
        request: ParcelFileDescriptor,
        callback: IHostBrokerCallback,
    ) {
        if (!active.get()) {
            request.closeQuietly()
            respondFailure(requestId, SourceFailure(SourceFailureCode.TRUST_INACTIVE), callback)
            return
        }
        if (pendingRequests.incrementAndGet() > MAX_PENDING_BROKER_REQUESTS) {
            pendingRequests.decrementAndGet()
            request.closeQuietly()
            respondFailure(requestId, SourceFailure(SourceFailureCode.BACKPRESSURE, retryable = true), callback)
            return
        }
        if (jobs.containsKey(requestId)) {
            pendingRequests.decrementAndGet()
            request.closeQuietly()
            respond(requestId, ExtensionProtocol.STATUS_INVALID_REQUEST, "duplicate request", callback)
            return
        }
        jobs[requestId] = scope.launch {
            try {
                concurrency.withPermit {
                    withTimeout(ExtensionProtocol.REQUEST_TIMEOUT_MS) {
                        val payload = PipePayload.readUtf8(request, ExtensionProtocol.MAX_NETWORK_REQUEST_BYTES)
                        val networkRequest = ExtensionWireJson.decode<SourceNetworkRequest>(payload)
                        val url = validateSourceNetworkRequest(networkRequest)
                        val response = followSourceRedirects(networkRequest, url) { redirectUrl ->
                            perform(
                                requestId = requestId,
                                networkRequest = networkRequest.copy(url = redirectUrl.toString()),
                                url = redirectUrl,
                            )
                        }
                        respond(
                            requestId,
                            ExtensionProtocol.STATUS_OK,
                            ExtensionWireJson.encode(response),
                            callback,
                        )
                    }
                }
            } catch (_: TimeoutCancellationException) {
                respondFailure(requestId, SourceFailure(SourceFailureCode.TIMED_OUT), callback)
            } catch (_: CancellationException) {
                respond(requestId, ExtensionProtocol.STATUS_CANCELLED, "cancelled", callback)
            } catch (error: Exception) {
                respondFailure(requestId, SourceFailures.fromThrowable(error), callback)
            } finally {
                request.closeQuietly()
                calls.remove(requestId)?.cancel()
                jobs.remove(requestId)
                pendingRequests.decrementAndGet()
            }
        }
    }

    override fun cancel(requestId: Long) {
        jobs.remove(requestId)?.cancel()
        calls.remove(requestId)?.cancel()
    }

    override fun executeNamedCookieOperation(
        requestId: Long,
        operation: Int,
        request: ParcelFileDescriptor,
        callback: IHostBrokerCallback,
    ) {
        if (!active.get()) {
            request.closeQuietly()
            respondFailure(requestId, SourceFailure(SourceFailureCode.TRUST_INACTIVE), callback)
            return
        }
        if (pendingRequests.incrementAndGet() > MAX_PENDING_BROKER_REQUESTS) {
            pendingRequests.decrementAndGet()
            request.closeQuietly()
            respondFailure(requestId, SourceFailure(SourceFailureCode.BACKPRESSURE, retryable = true), callback)
            return
        }
        if (jobs.containsKey(requestId)) {
            pendingRequests.decrementAndGet()
            request.closeQuietly()
            respond(requestId, ExtensionProtocol.STATUS_INVALID_REQUEST, "duplicate request", callback)
            return
        }
        jobs[requestId] = scope.launch {
            try {
                concurrency.withPermit {
                    withTimeout(ExtensionProtocol.REQUEST_TIMEOUT_MS) {
                        val payload = PipePayload.readUtf8(request, ExtensionProtocol.MAX_CONTROL_BYTES)
                        val result = executeNamedCookieOperation(
                            identity = identity,
                            cookieJar = cookieJar,
                            operation = operation,
                            payload = payload,
                        )
                        respond(requestId, ExtensionProtocol.STATUS_OK, result, callback)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                respondFailure(requestId, SourceFailure(SourceFailureCode.TIMED_OUT), callback)
            } catch (_: CancellationException) {
                respond(requestId, ExtensionProtocol.STATUS_CANCELLED, "cancelled", callback)
            } catch (error: Exception) {
                respondFailure(requestId, SourceFailures.fromThrowable(error), callback)
            } finally {
                request.closeQuietly()
                jobs.remove(requestId)
                pendingRequests.decrementAndGet()
            }
        }
    }

    fun revoke() {
        if (!active.compareAndSet(true, false)) return
        invalidateInFlight()
        scope.cancel()
    }

    /** Cancels requests crossing an authentication/generation boundary without disabling public reads. */
    fun invalidateInFlight() {
        jobs.values.forEach(Job::cancel)
        calls.values.forEach(Call::cancel)
        jobs.clear()
        calls.clear()
    }

    private fun perform(
        requestId: Long,
        networkRequest: SourceNetworkRequest,
        url: HttpUrl,
    ): SourceNetworkResponse {
        val client = sourceRequestClient(baseClient, cookieJar)
        fun buildRequest(forceRefresh: Boolean): Request =
            Request.Builder().url(url).method(networkRequest.method, null).apply {
                networkRequest.headers.forEach { (name, value) -> addHeader(name, value) }
                // OAuth providers attach credentials only to their own API hosts.
                val bearer = oauthCredentialProvider.authorizationHeader(
                    identity,
                    url,
                    forceRefresh = forceRefresh,
                )
                if (bearer != null) {
                    header("Authorization", bearer)
                } else {
                    oauth1CredentialProvider.authorizationHeader(identity, networkRequest.method, url)
                        ?.let { oauth1 -> header("Authorization", oauth1) }
                }
            }.build()

        fun executeOnce(request: Request): SourceNetworkResponse {
            val call = client.newCall(request)
            calls[requestId] = call
            return call.execute().use { response ->
                val responseHeaders = response.headers.names()
                    .filterNot { it.equals("set-cookie", ignoreCase = true) }
                    .take(48)
                    .associateWith { response.header(it).orEmpty().take(4_096) }
                SourceNetworkResponse(
                    code = response.code,
                    headers = responseHeaders,
                    body = if (response.code in REDIRECT_STATUS_CODES) {
                        ByteArray(0)
                    } else {
                        response.body.readBounded(ExtensionProtocol.MAX_NETWORK_RESPONSE_BYTES)
                    },
                )
            }
        }

        return try {
            val initialRequest = buildRequest(forceRefresh = false)
            val initialResponse = executeOnce(initialRequest)
            if (shouldRetryBearer401(initialRequest, initialResponse)) {
                val refreshedRequest = buildRequest(forceRefresh = true)
                if (refreshedRequest.header("Authorization") != null) {
                    executeOnce(refreshedRequest)
                } else {
                    initialResponse
                }
            } else {
                initialResponse
            }
        } finally {
            calls.remove(requestId)
        }
    }
}

/** Every broker request uses this Source's own cookie jar; redirects are followed by the Host. */
internal fun sourceRequestClient(baseClient: OkHttpClient, cookieJar: CookieJar): OkHttpClient =
    baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .proxy(Proxy.NO_PROXY)
        .dns(GlobalOnlyDns)
        .cookieJar(cookieJar)
        .cache(null)
        .build()

internal fun shouldRetryBearer401(request: Request, response: SourceNetworkResponse): Boolean =
    response.code == 401 &&
        request.header("Authorization")?.startsWith("Bearer ", ignoreCase = true) == true

internal fun executeNamedCookieOperation(
    identity: SourceIdentity,
    cookieJar: CookieJar,
    operation: Int,
    payload: String,
    now: Long = System.currentTimeMillis(),
    packageSuffix: String = BuildConfig.EXTENSION_PACKAGE_SUFFIX,
): String = when (operation) {
    ExtensionProtocol.COOKIE_OP_PTT_ADULT_CONSENT_STATUS -> {
        require(identity.packageName == PTT_PACKAGE + packageSuffix && identity.sourceId == PTT_SOURCE) {
            "PTT consent capability belongs to a different Source"
        }
        val consentUrl = requireNotNull("https://$PTT_CONSENT_HOST/".toHttpUrlOrNull())
        ExtensionWireJson.encode(
            cookieJar.loadForRequest(consentUrl).any { cookie ->
                cookie.name == "over18" &&
                    cookie.value == "1" &&
                    cookie.domain == PTT_CONSENT_HOST &&
                    cookie.hostOnly &&
                    cookie.path == "/"
            },
        )
    }
    ExtensionProtocol.COOKIE_OP_EYNY_CHALLENGE_PROOF -> {
        require(identity.packageName == EYNY_PACKAGE + packageSuffix && identity.sourceId == EYNY_SOURCE) {
            "EYNY challenge capability belongs to a different Source"
        }
        val proof = ExtensionWireJson.decode<EynyChallengeProof>(payload)
        val proofHost = proof.host.lowercase(Locale.ROOT)
        require(proofHost == EYNY_COOKIE_DOMAIN || proofHost.endsWith(".$EYNY_COOKIE_DOMAIN")) {
            "EYNY proof host is outside the EYNY cookie domain"
        }
        val origin = requireNotNull("https://${proof.host}/".toHttpUrlOrNull())
        val expiresAt = now + EYNY_PROOF_TTL_MILLIS
        val values = listOf(
            "${proof.cookiePrefix}_n" to proof.nonce.toString(),
            "${proof.cookiePrefix}_ts" to proof.timestamp,
            "${proof.cookiePrefix}_ch" to proof.challenge,
        )
        cookieJar.saveFromResponse(
            origin,
            values.flatMap { (name, value) ->
                val domainCookie = okhttp3.Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(EYNY_COOKIE_DOMAIN)
                        .path("/")
                        .secure()
                        .expiresAt(expiresAt)
                        .build()
                if (proof.host == EYNY_COOKIE_DOMAIN) {
                    // A host-only and Domain cookie have the same RFC identity here; keep the
                    // wider fixed-domain form deliberately instead of relying on merge order.
                    listOf(domainCookie)
                } else {
                    listOf(
                        okhttp3.Cookie.Builder()
                            .name(name)
                            .value(value)
                            .hostOnlyDomain(proof.host)
                            .path("/")
                            .secure()
                            .expiresAt(expiresAt)
                            .build(),
                        domainCookie,
                    )
                }
            },
        )
        ExtensionWireJson.encode(true)
    }
    else -> throw IllegalArgumentException("Unknown named cookie operation")
}

/** Transport-safety checks only: any public HTTPS host is allowed. */
internal fun validateSourceNetworkRequest(request: SourceNetworkRequest): HttpUrl {
    fun reject(code: SourceFailureCode, observedHost: String? = null): Nothing =
        throw SourceFailureException(
            SourceFailure(
                code = code,
                operation = request.operation,
                observedHost = observedHost,
            ).sanitized(),
        )

    if (request.operation.length !in 1..64) reject(SourceFailureCode.INVALID_REQUEST)
    val method = request.method.uppercase(Locale.ROOT)
    if (method != request.method || method !in setOf("GET", "HEAD")) reject(SourceFailureCode.HOST_POLICY)
    if (request.body != null) reject(SourceFailureCode.INVALID_REQUEST)
    if (request.headers.size > 24) reject(SourceFailureCode.INVALID_REQUEST)
    request.headers.forEach { (name, value) ->
        if (name.length !in 1..64 || value.length > 4_096) reject(SourceFailureCode.INVALID_REQUEST)
        if (name.lowercase(Locale.ROOT) in FORBIDDEN_EXTENSION_HEADERS) reject(SourceFailureCode.HOST_POLICY)
        if ('\r' in value || '\n' in value) reject(SourceFailureCode.INVALID_REQUEST)
    }

    val url = request.url.toHttpUrlOrNull() ?: reject(SourceFailureCode.INVALID_REQUEST)
    val observedHost = url.host.lowercase(Locale.ROOT)
    if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.host.isIpLiteral()
    ) {
        reject(SourceFailureCode.HOST_POLICY, observedHost)
    }
    return url
}

/**
 * Follows only bounded, same-origin redirects in the Host process. The extension receives the
 * terminal response but never gains ambient OkHttp redirect authority.
 */
internal fun followSourceRedirects(
    request: SourceNetworkRequest,
    initialUrl: HttpUrl,
    execute: (url: HttpUrl) -> SourceNetworkResponse,
): SourceNetworkResponse = followBoundedSameOriginRedirects(
    initialUrl = initialUrl,
    operation = request.operation,
    validateRedirect = { redirectUrl -> validateSourceNetworkRequest(request.copy(url = redirectUrl.toString())) },
    execute = execute,
)

internal fun followBoundedSameOriginRedirects(
    initialUrl: HttpUrl,
    operation: String,
    validateRedirect: (HttpUrl) -> Unit,
    execute: (HttpUrl) -> SourceNetworkResponse,
): SourceNetworkResponse {
    var currentUrl = initialUrl
    val visitedUrls = linkedSetOf(initialUrl.toString())

    repeat(MAX_SOURCE_REDIRECTS + 1) { requestIndex ->
        val response = execute(currentUrl)
        if (response.code !in REDIRECT_STATUS_CODES) return response

        val location = response.headers.entries
            .firstOrNull { (name, _) -> name.equals("location", ignoreCase = true) }
            ?.value
        val redirectUrl = location
            ?.let { value -> runCatching { currentUrl.resolve(value) }.getOrNull() }
            ?: throwRedirectFailure(SourceFailureCode.SITE_UNAVAILABLE, operation)

        if (!redirectUrl.isHttps ||
            redirectUrl.port != 443 ||
            redirectUrl.username.isNotEmpty() ||
            redirectUrl.password.isNotEmpty()
        ) {
            throwRedirectFailure(
                code = SourceFailureCode.HOST_POLICY,
                operation = operation,
                observedHost = redirectUrl.host,
                allowedHosts = listOf(initialUrl.host),
            )
        }

        // A cross-origin redirect is never followed with the initial request's authority. Return
        // the empty redirect response to the isolated Source instead; it may issue a new request,
        // which the broker validates afresh.
        if (!redirectUrl.hasSameOrigin(initialUrl)) return response

        validateRedirect(redirectUrl)
        if (!visitedUrls.add(redirectUrl.toString()) || requestIndex == MAX_SOURCE_REDIRECTS) {
            throwRedirectFailure(SourceFailureCode.SITE_UNAVAILABLE, operation)
        }
        currentUrl = redirectUrl
    }
    throwRedirectFailure(SourceFailureCode.SITE_UNAVAILABLE, operation)
}

private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)

private fun HttpUrl.hasSameOrigin(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port

private fun throwRedirectFailure(
    code: SourceFailureCode,
    operation: String,
    observedHost: String? = null,
    allowedHosts: List<String> = emptyList(),
): Nothing = throw SourceFailureException(
    SourceFailure(
        code = code,
        operation = operation,
        observedHost = observedHost,
        allowedHosts = allowedHosts,
    ).sanitized(),
)

private object GlobalOnlyDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        require(!hostname.isIpLiteral()) { "IP literals are forbidden" }
        val addresses = Dns.SYSTEM.lookup(hostname)
        require(addresses.isNotEmpty() && addresses.all(InetAddress::isGloballyRoutable)) {
            "DNS returned a non-global address"
        }
        return addresses
    }
}

private fun String.isIpLiteral(): Boolean =
    matches(Regex("[0-9.]+")) || ':' in this

private fun InetAddress.isGloballyRoutable(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return false
    }
    val bytes = address
    return when (this) {
        is Inet4Address -> {
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            !(first == 0 || first == 100 && second in 64..127 || first >= 224 || first == 169 && second == 254)
        }
        is Inet6Address -> {
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            !(first and 0xfe == 0xfc || first == 0xfe && second and 0xc0 == 0x80)
        }
        else -> false
    }
}

private fun ResponseBody?.readBounded(maxBytes: Int): ByteArray {
    if (this == null) return ByteArray(0)
    byteStream().use { input ->
        val output = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IOException("Response exceeded byte limit")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }
}

private fun respond(
    requestId: Long,
    status: Int,
    message: String,
    callback: IHostBrokerCallback,
) {
    val pipe = PipePayload.writeUtf8(message.take(ExtensionProtocol.MAX_NETWORK_RESPONSE_BYTES))
    runCatching { callback.onResult(requestId, status, pipe) }
    pipe.closeQuietly()
}

private fun respondFailure(
    requestId: Long,
    failure: SourceFailure,
    callback: IHostBrokerCallback,
) {
    respond(
        requestId,
        ExtensionProtocol.STATUS_SOURCE_FAILURE,
        SourceFailureWire.encode(failure),
        callback,
    )
}

private fun ParcelFileDescriptor.closeQuietly() {
    runCatching { close() }
}
