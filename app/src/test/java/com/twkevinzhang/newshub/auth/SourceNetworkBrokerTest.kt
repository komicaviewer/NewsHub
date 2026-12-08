package com.twkevinzhang.newshub.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import com.twkevinzhang.extension_api.NetworkOperations
import com.twkevinzhang.extension_api.SourceNetworkRequest
import com.twkevinzhang.extension_api.SourceNetworkResponse
import com.twkevinzhang.extension_api.SourceIdentity
import com.twkevinzhang.extension_api.SourceFailureCode
import com.twkevinzhang.extension_api.SourceFailureException
import com.twkevinzhang.extension_api.ExtensionProtocol
import com.twkevinzhang.extension_api.ExtensionWireJson
import com.twkevinzhang.extension_api.EynyChallengeProof
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class SourceNetworkBrokerTest {
    @Test fun `accepts any public https host`() {
        listOf(
            "https://news.example/threads/123",
            "https://cdn.other-site.example/images/a.png?size=large",
            "https://api.example.org/",
        ).forEach { candidate ->
            val url = validateSourceNetworkRequest(
                SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", candidate),
            )
            assertEquals(candidate.toHttpUrl(), url)
        }
        assertEquals(
            "news.example",
            validateSourceNetworkRequest(
                SourceNetworkRequest(NetworkOperations.SOURCE_READ, "HEAD", "https://news.example/"),
            ).host,
        )
    }

    @Test fun `broker requests always carry this Source's own cookie jar`() {
        val jar = RecordingCookieJar()
        val client = sourceRequestClient(OkHttpClient(), jar)

        assertSame(jar, client.cookieJar)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertEquals(null, client.cache)
    }

    @Test fun `only bearer 401 is eligible for one refresh retry`() {
        val bearer = Request.Builder().url("https://news.example/threads/1")
            .header("Authorization", "Bearer expired")
            .build()
        val oauth1 = bearer.newBuilder()
            .header("Authorization", "OAuth oauth_signature=\"signed\"")
            .build()

        assertTrue(shouldRetryBearer401(bearer, networkResponse(401)))
        assertFalse(shouldRetryBearer401(oauth1, networkResponse(401)))
        assertFalse(shouldRetryBearer401(bearer, networkResponse(403)))
    }

    @Test fun `rejects mutation methods and request bodies`() {
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "DELETE", "https://news.example/threads/123"))
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "POST", "https://news.example/threads/123"))
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "get", "https://news.example/threads/123"))
        assertRejected(
            SourceNetworkRequest(
                NetworkOperations.SOURCE_READ,
                "GET",
                "https://news.example/threads/123",
                body = ByteArray(1),
            ),
        )
    }

    @Test fun `rejects unsafe transports and credential headers`() {
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", "http://news.example/threads/123"))
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", "https://news.example:8443/threads/123"))
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", "https://u:p@news.example/threads/123"))
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", "https://127.0.0.1/threads/123"))
        assertRejected(SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", "https://[::1]/threads/123"))
        listOf("Cookie", "Authorization", "Host", "Proxy-Authorization").forEach { header ->
            assertRejected(
                SourceNetworkRequest(
                    NetworkOperations.SOURCE_READ,
                    "GET",
                    "https://news.example/threads/123",
                    headers = mapOf(header to "session=stolen"),
                ),
            )
        }
    }

    @Test fun `bounds extension headers`() {
        assertRejected(
            SourceNetworkRequest(
                NetworkOperations.SOURCE_READ,
                "GET",
                "https://news.example/",
                headers = (1..25).associate { "X-Header-$it" to "v" },
            ),
        )
        assertRejected(
            SourceNetworkRequest(
                NetworkOperations.SOURCE_READ,
                "GET",
                "https://news.example/",
                headers = mapOf("X-Header" to "a\r\nInjected: 1"),
            ),
        )
    }

    @Test fun `transport failure exposes only bounded host evidence`() {
        val error = runCatching {
            validateSourceNetworkRequest(
                SourceNetworkRequest(NetworkOperations.SOURCE_READ, "GET", "http://evil.example/private?token=secret"),
            )
        }.exceptionOrNull() as SourceFailureException

        assertEquals(SourceFailureCode.HOST_POLICY, error.failure.code)
        assertEquals(NetworkOperations.SOURCE_READ, error.failure.operation)
        assertEquals("evil.example", error.failure.observedHost)
        assertTrue(error.failure.allowedHosts.isEmpty())
        assertFalse(error.toString().contains("private"))
        assertFalse(error.toString().contains("secret"))
    }

    @Test fun `follows each supported same-origin redirect status`() {
        listOf(301, 302, 307, 308).forEach { redirectStatus ->
            val request = sourceReadRequest("https://news.example/threads/start")
            val requestedUrls = mutableListOf<String>()

            val response = followSourceRedirects(request, request.url.toHttpUrl()) { url ->
                requestedUrls += url.toString()
                if (requestedUrls.size == 1) {
                    networkResponse(redirectStatus, "/threads/final")
                } else {
                    networkResponse(200)
                }
            }

            assertEquals(200, response.code)
            assertEquals(
                listOf(
                    "https://news.example/threads/start",
                    "https://news.example/threads/final",
                ),
                requestedUrls,
            )
        }
    }

    @Test fun `resolves protocol-relative redirect on the same origin`() {
        val request = sourceReadRequest("https://news.example/threads/start")
        val requestedUrls = mutableListOf<String>()

        val response = followSourceRedirects(request, request.url.toHttpUrl()) { url ->
            requestedUrls += url.toString()
            if (requestedUrls.size == 1) {
                networkResponse(302, "//news.example/threads/final?generation=2")
            } else {
                networkResponse(200)
            }
        }

        assertEquals(200, response.code)
        assertEquals(
            "https://news.example/threads/final?generation=2",
            requestedUrls.last(),
        )
    }

    @Test fun `returns cross-origin redirect without following it`() {
        val request = sourceReadRequest("https://news.example/threads/start")
        var requestCount = 0

        val response = followSourceRedirects(request, request.url.toHttpUrl()) { _ ->
            requestCount += 1
            networkResponse(302, "https://other.example/threads/final")
        }

        assertEquals(1, requestCount)
        assertEquals(302, response.code)
        assertEquals("https://other.example/threads/final", response.headers["Location"])
    }

    @Test fun `rejects insecure cross-origin redirect`() {
        val request = sourceReadRequest("https://news.example/threads/start")

        val failure = captureSourceFailure {
            followSourceRedirects(request, request.url.toHttpUrl()) { _ ->
                networkResponse(302, "http://other.example/threads/final")
            }
        }

        assertEquals(SourceFailureCode.HOST_POLICY, failure.failure.code)
        assertEquals("other.example", failure.failure.observedHost)
    }

    @Test fun `stops a redirect loop without leaking the URL`() {
        val request = sourceReadRequest("https://news.example/threads/start")
        var requestCount = 0

        val failure = captureSourceFailure {
            followSourceRedirects(request, request.url.toHttpUrl()) { _ ->
                requestCount += 1
                when (requestCount) {
                    1 -> networkResponse(302, "/threads/next")
                    else -> networkResponse(302, "/threads/start")
                }
            }
        }

        assertEquals(SourceFailureCode.SITE_UNAVAILABLE, failure.failure.code)
        assertEquals(2, requestCount)
        assertFalse(failure.toString().contains("threads"))
    }

    @Test fun `missing or malformed redirect location is site unavailable`() {
        listOf<String?>(null, "https://[invalid").forEach { location ->
            val request = sourceReadRequest("https://news.example/threads/start")
            var requestCount = 0

            val failure = captureSourceFailure {
                followSourceRedirects(request, request.url.toHttpUrl()) { _ ->
                    requestCount += 1
                    networkResponse(302, location)
                }
            }

            assertEquals(SourceFailureCode.SITE_UNAVAILABLE, failure.failure.code)
            assertEquals(1, requestCount)
        }
    }

    @Test fun `stops before issuing a sixth redirected request`() {
        val request = sourceReadRequest("https://news.example/threads/start")
        var requestCount = 0

        val failure = captureSourceFailure {
            followSourceRedirects(request, request.url.toHttpUrl()) { _ ->
                requestCount += 1
                networkResponse(302, "/threads/hop-$requestCount")
            }
        }

        assertEquals(SourceFailureCode.SITE_UNAVAILABLE, failure.failure.code)
        assertEquals(MAX_SOURCE_REDIRECTS + 1, requestCount)
    }

    @Test fun `PTT capability reveals only the fixed consent predicate`() {
        val jar = RecordingCookieJar(
            listOf(
                Cookie.Builder().name("over18").value("1")
                    .hostOnlyDomain("www.ptt.cc").path("/").secure().build(),
                Cookie.Builder().name("session").value("secret")
                    .hostOnlyDomain("www.ptt.cc").path("/").secure().build(),
            ),
        )
        val result = executeNamedCookieOperation(
            identity = SourceIdentity(
                "com.twkevinzhang.newshub.extension.ptt",
                "trusted-signer",
                "com.twkevinzhang.newshub.extension.ptt",
            ),
            cookieJar = jar,
            operation = ExtensionProtocol.COOKIE_OP_PTT_ADULT_CONSENT_STATUS,
            payload = "{}",
        )
        assertTrue(ExtensionWireJson.decode<Boolean>(result))
        assertTrue(jar.saved.isEmpty())
    }

    @Test fun `PTT capability cannot be used by a different Source`() {
        assertNamedRejected {
            executeNamedCookieOperation(
                identity = SourceIdentity("attacker.package", "trusted-signer", "attacker.source"),
                cookieJar = RecordingCookieJar(),
                operation = ExtensionProtocol.COOKIE_OP_PTT_ADULT_CONSENT_STATUS,
                payload = "{}",
            )
        }
    }

    @Test fun `PTT capability rejects parent-domain consent lookalike`() {
        val jar = RecordingCookieJar(
            listOf(
                Cookie.Builder().name("over18").value("1")
                    .domain("ptt.cc").path("/").secure().build(),
            ),
        )
        val result = executeNamedCookieOperation(
            identity = SourceIdentity(PTT_PACKAGE_FOR_TEST, "trusted-signer", PTT_SOURCE_FOR_TEST),
            cookieJar = jar,
            operation = ExtensionProtocol.COOKIE_OP_PTT_ADULT_CONSENT_STATUS,
            payload = "{}",
        )
        assertFalse(ExtensionWireJson.decode<Boolean>(result))
    }

    @Test fun `PTT consent accepts the dev package only with the matching suffix`() {
        val jar = RecordingCookieJar(
            listOf(
                Cookie.Builder().name("over18").value("1")
                    .hostOnlyDomain("www.ptt.cc").path("/").secure().build(),
            ),
        )
        val devIdentity = SourceIdentity("$PTT_PACKAGE_FOR_TEST.debug", "trusted-signer", PTT_SOURCE_FOR_TEST)
        val result = executeNamedCookieOperation(
            identity = devIdentity,
            cookieJar = jar,
            operation = ExtensionProtocol.COOKIE_OP_PTT_ADULT_CONSENT_STATUS,
            payload = "{}",
            packageSuffix = ".debug",
        )
        assertTrue(ExtensionWireJson.decode<Boolean>(result))
        assertThrows(IllegalArgumentException::class.java) {
            executeNamedCookieOperation(
                identity = devIdentity,
                    cookieJar = jar,
                operation = ExtensionProtocol.COOKIE_OP_PTT_ADULT_CONSENT_STATUS,
                payload = "{}",
                packageSuffix = "",
            )
        }
    }

    @Test fun `EYNY capability blindly writes only fixed proof cookies`() {
        listOf("www51.eyny.com", "www52.eyny.com", "www54.eyny.com").forEach { host ->
            val jar = RecordingCookieJar()
            val now = 1_800_000_000_000L
            val proof = EynyChallengeProof(
                host = host,
                cookiePrefix = "9bd3f9c",
                nonce = 119_310,
                timestamp = "1784585056",
                challenge = "0979c1c29ad14faae09cf23af6e79666",
            )
            val result = executeNamedCookieOperation(
                identity = SourceIdentity(
                    "com.twkevinzhang.newshub.extension.eyny",
                    "trusted-signer",
                    "com.twkevinzhang.eyny",
                ),
                cookieJar = jar,
                operation = ExtensionProtocol.COOKIE_OP_EYNY_CHALLENGE_PROOF,
                payload = ExtensionWireJson.encode(proof),
                now = now,
            )
            assertTrue(ExtensionWireJson.decode<Boolean>(result))
            assertEquals(6, jar.saved.size)
            assertEquals(
                setOf("9bd3f9c_n", "9bd3f9c_ts", "9bd3f9c_ch"),
                jar.saved.mapTo(linkedSetOf()) { it.name },
            )
            assertEquals(setOf(host, "eyny.com"), jar.saved.mapTo(linkedSetOf()) { it.domain })
            assertTrue(jar.saved.all { it.path == "/" && it.secure })
            assertTrue(jar.saved.all { it.expiresAt == now + 86_400_000L })
            assertFalse(jar.saved.any { it.name == "session" || it.name == "auth" })
        }
    }

    @Test fun `EYNY apex proof avoids duplicate RFC cookie identities`() {
        val jar = RecordingCookieJar()
        executeNamedCookieOperation(
            identity = SourceIdentity(
                "com.twkevinzhang.newshub.extension.eyny",
                "trusted-signer",
                "com.twkevinzhang.eyny",
            ),
            cookieJar = jar,
            operation = ExtensionProtocol.COOKIE_OP_EYNY_CHALLENGE_PROOF,
            payload = ExtensionWireJson.encode(
                EynyChallengeProof(
                    host = "eyny.com",
                    cookiePrefix = "9bd3f9c",
                    nonce = 4,
                    timestamp = "1784585056",
                    challenge = "0979c1c29ad14faae09cf23af6e79666",
                ),
            ),
        )
        assertEquals(3, jar.saved.size)
        assertTrue(jar.saved.all { it.domain == "eyny.com" && !it.hostOnly })
    }

    @Test fun `EYNY capability rejects proof hosts outside the EYNY domain`() {
        assertNamedRejected {
            executeNamedCookieOperation(
                identity = SourceIdentity(
                    "com.twkevinzhang.newshub.extension.eyny",
                    "trusted-signer",
                    "com.twkevinzhang.eyny",
                ),
                cookieJar = RecordingCookieJar(),
                operation = ExtensionProtocol.COOKIE_OP_EYNY_CHALLENGE_PROOF,
                payload = """{"host":"evil.example","cookiePrefix":"9bd3f9c","nonce":4,""" +
                    """"timestamp":"1784585056","challenge":"0979c1c29ad14faae09cf23af6e79666"}""",
            )
        }
    }

    @Test fun `EYNY capability cannot be used by a different Source`() {
        assertNamedRejected {
            executeNamedCookieOperation(
                identity = SourceIdentity("attacker.package", "trusted-signer", "com.twkevinzhang.eyny"),
                cookieJar = RecordingCookieJar(),
                operation = ExtensionProtocol.COOKIE_OP_EYNY_CHALLENGE_PROOF,
                payload = "{}",
            )
        }
    }

    private fun assertRejected(request: SourceNetworkRequest) {
        try {
            validateSourceNetworkRequest(request)
            fail("Expected request to be rejected")
        } catch (_: SourceFailureException) {
            // expected
        }
    }

    private fun sourceReadRequest(url: String) = SourceNetworkRequest(
        operation = NetworkOperations.SOURCE_READ,
        method = "GET",
        url = url,
    )

    private fun networkResponse(code: Int, location: String? = null) = SourceNetworkResponse(
        code = code,
        headers = location?.let { mapOf("Location" to it) }.orEmpty(),
        body = ByteArray(0),
    )

    private fun captureSourceFailure(block: () -> Unit): SourceFailureException {
        val error = runCatching(block).exceptionOrNull()
        if (error !is SourceFailureException) {
            fail("Expected SourceFailureException, got ${error?.javaClass?.simpleName}")
        }
        return error as SourceFailureException
    }

    private fun assertNamedRejected(block: () -> Unit) {
        try {
            block()
            fail("Expected named capability to be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    private class RecordingCookieJar(initial: List<Cookie> = emptyList()) : CookieJar {
        private val existing = initial.toMutableList()
        val saved = mutableListOf<Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            saved += cookies
            existing += cookies
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> = existing.filter { it.matches(url) }
    }

    private companion object {
        const val PTT_PACKAGE_FOR_TEST = "com.twkevinzhang.newshub.extension.ptt"
        const val PTT_SOURCE_FOR_TEST = "com.twkevinzhang.newshub.extension.ptt"
    }
}
