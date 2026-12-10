package com.twkevinzhang.newshub.ai

import com.google.gson.JsonParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiClientTest {
    private val server = MockWebServer()
    private val client = AiClient(OkHttpClient())

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    private fun config(cfId: String = "", cfSecret: String = "") =
        AiConfig(server.url("/").toString().removeSuffix("/"), "t", "m", cfId, cfSecret)

    private fun answer(content: String) =
        MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"$content"}}]}""")

    private suspend fun errorOf(block: suspend () -> Unit): AiError {
        try {
            block()
        } catch (error: AiError) {
            return error
        }
        fail("expected AiError")
        throw AssertionError()
    }

    @Test
    fun complete_sendsHeadersAndUserMessage() = runTest {
        server.enqueue(answer("hola"))

        assertEquals("hola", client.complete(config("id", "secret"), "say hi"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer t", request.getHeader("Authorization"))
        assertEquals("id", request.getHeader("CF-Access-Client-Id"))
        assertEquals("secret", request.getHeader("CF-Access-Client-Secret"))
        val body = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals("m", body.get("model").asString)
        assertEquals(false, body.get("stream").asBoolean)
        val messages = body.getAsJsonArray("messages")
        assertEquals(1, messages.size())
        assertEquals("user", messages[0].asJsonObject.get("role").asString)
        assertEquals("say hi", messages[0].asJsonObject.get("content").asString)
    }

    @Test
    fun complete_omitsEmptyCloudflareHeaders() = runTest {
        server.enqueue(answer("ok"))

        client.complete(config(), "p")

        val request = server.takeRequest()
        assertNull(request.getHeader("CF-Access-Client-Id"))
        assertNull(request.getHeader("CF-Access-Client-Secret"))
    }

    @Test
    fun complete_doesNotRunInterceptorsOfSuppliedClient() = runTest {
        server.enqueue(answer("ok"))
        val spy = Interceptor { throw AssertionError("interceptor must not see AI requests") }
        val http = OkHttpClient.Builder().addInterceptor(spy).addNetworkInterceptor(spy).build()

        assertEquals("ok", AiClient(http).complete(config(), "p"))
    }

    @Test
    fun complete_doesNotFollowRedirect() = runTest {
        val other = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", other.url("/login")))

            assertEquals(AiError.Auth, errorOf { client.complete(config(), "p") })
            assertEquals(0, other.requestCount)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun complete_mapsErrors() = runTest {
        listOf(401 to AiError.Auth, 403 to AiError.Auth, 500 to AiError.Http(500)).forEach { (code, error) ->
            server.enqueue(MockResponse().setResponseCode(code))
            assertEquals(error, errorOf { client.complete(config(), "p") })
        }
        listOf("<html>login</html>", "{}", """{"choices":[]}""", """{"choices":[{"message":{"content":null}}]}""")
            .forEach { body ->
                server.enqueue(MockResponse().setBody(body))
                assertEquals(body, AiError.BadResponse, errorOf { client.complete(config(), "p") })
            }
    }

    @Test
    fun complete_mapsUnreachableServerToNetwork() = runTest {
        val unreachable = config()
        server.shutdown()

        assertEquals(AiError.Network, errorOf { client.complete(unreachable, "p") })
    }

    @Test
    fun complete_doesNotResendWhenConnectionDropsAfterRequest() = runTest {
        // The first call pools the connection; OkHttp's silent retry applies to reused ones.
        server.enqueue(answer("ok"))
        client.complete(config(), "p")
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(answer("billed twice"))

        assertEquals(AiError.Network, errorOf { client.complete(config(), "p") })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun complete_doesNotResendOn408() = runTest {
        server.enqueue(MockResponse().setResponseCode(408))
        server.enqueue(answer("billed twice"))

        assertEquals(AiError.Http(408), errorOf { client.complete(config(), "p") })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun complete_doesNotResendOn503WithImmediateRetryAfter() = runTest {
        server.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After", "0"))
        server.enqueue(answer("billed twice"))

        assertEquals(AiError.Http(503), errorOf { client.complete(config(), "p") })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun complete_givesUpAfterTwoRateLimitRetries() = runTest {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(429)) }

        assertEquals(AiError.RateLimited, errorOf { client.complete(config(), "p") })
        assertEquals(3, server.requestCount)
        assertEquals(20_000L, currentTime)
    }

    @Test
    fun complete_succeedsAfterRateLimitRetry() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(answer("ok"))

        assertEquals("ok", client.complete(config(), "p"))
        assertEquals(10_000L, currentTime)
    }

    @Test
    fun listModels_returnsIds() = runTest {
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"a"},{"id":"b"}]}"""))

        assertEquals(listOf("a", "b"), client.listModels(config()))

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/v1/models", request.path)
        assertEquals("Bearer t", request.getHeader("Authorization"))
    }

    @Test
    fun stream_asksForAStreamAndEmitsDeltas() = runTest {
        server.enqueue(sseReply("ho", "la"))
        val deltas = mutableListOf<String>()

        assertEquals("hola", client.stream(config(), "say hi") { deltas += it })

        assertEquals(listOf("ho", "la"), deltas)
        val body = JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject
        assertEquals(true, body.get("stream").asBoolean)
    }

    @Test
    fun stream_plainReplyArrivesAsOneDelta() = runTest {
        server.enqueue(answer("hola"))
        val deltas = mutableListOf<String>()

        assertEquals("hola", client.stream(config(), "say hi") { deltas += it })

        assertEquals(listOf("hola"), deltas)
    }
}
