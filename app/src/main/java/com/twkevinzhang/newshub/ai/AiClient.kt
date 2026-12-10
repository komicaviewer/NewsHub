package com.twkevinzhang.newshub.ai

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

sealed class AiError : Exception() {
    data object Auth : AiError()
    data object RateLimited : AiError()
    data class Http(val code: Int) : AiError()
    data object BadResponse : AiError()
    data object Network : AiError()

    /** A reply that only reaches the screen through the cache could not be saved. */
    data object Storage : AiError()
}

private const val MAX_RATE_LIMIT_RETRIES = 2
private const val RATE_LIMIT_DELAY_MILLIS = 10_000L
private const val READ_TIMEOUT_SECONDS = 120L

/** OpenAI-compatible client. [config] must come from [validated]. */
@Singleton
class AiClient(http: OkHttpClient) {
    /** A client of its own, so the app-wide logging interceptor never sees credentials. */
    @Inject
    constructor() : this(OkHttpClient())

    private val http = http.newBuilder()
        .apply {
            interceptors().clear()
            networkInterceptors().clear()
            // OkHttp re-sends on 503 + "Retry-After: 0", even for a one-shot body.
            addNetworkInterceptor { chain ->
                chain.proceed(chain.request()).newBuilder().removeHeader("Retry-After").build()
            }
        }
        // A redirect is typically a login wall; following it would leak the Cloudflare headers.
        .followRedirects(false)
        .followSslRedirects(false)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
    private val mutex = Mutex()

    suspend fun listModels(config: AiConfig): List<String> =
        send(request(config, "/v1/models")) { json ->
            json.getAsJsonArray("data").map { it.asJsonObject.getAsJsonPrimitive("id").asString }
        }

    suspend fun complete(config: AiConfig, prompt: String): String {
        val message = JsonObject().apply {
            addProperty("role", "user")
            addProperty("content", prompt)
        }
        val body = JsonObject().apply {
            addProperty("model", config.model)
            add("messages", JsonArray().apply { add(message) })
            addProperty("stream", false)
        }
        val request = request(config, "/v1/chat/completions")
            .newBuilder()
            .post(oneShot(body.toString().toRequestBody("application/json".toMediaType())))
            .build()
        return send(request) { json ->
            val content = json.getAsJsonArray("choices")[0].asJsonObject
                .getAsJsonObject("message")
                .getAsJsonPrimitive("content")
                .asString
            require(content.isNotBlank())
            content
        }
    }

    /** Each send is billed: OkHttp must not silently repeat it after a dropped connection or a 408. */
    private fun oneShot(body: RequestBody) = object : RequestBody() {
        override fun contentType() = body.contentType()
        override fun contentLength() = body.contentLength()
        override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
        override fun isOneShot() = true
    }

    private fun request(config: AiConfig, path: String): Request = Request.Builder()
        .url(config.baseUrl + path)
        .header("Authorization", "Bearer ${config.token}")
        .apply {
            if (config.cfClientId.isNotEmpty()) header("CF-Access-Client-Id", config.cfClientId)
            if (config.cfClientSecret.isNotEmpty()) header("CF-Access-Client-Secret", config.cfClientSecret)
        }
        .build()

    /** One request at a time, including the rate-limit back-off. */
    private suspend fun <T> send(request: Request, parse: (JsonObject) -> T): T = mutex.withLock {
        var retries = 0
        var result = execute(request)
        while (result.first == 429 && retries < MAX_RATE_LIMIT_RETRIES) {
            delay(RATE_LIMIT_DELAY_MILLIS)
            retries++
            result = execute(request)
        }
        val (code, body) = result
        when (code) {
            in 200..299 -> runCatching { parse(JsonParser.parseString(body).asJsonObject) }
                .getOrElse { throw AiError.BadResponse }
            in 300..399, 401, 403 -> throw AiError.Auth
            429 -> throw AiError.RateLimited
            else -> throw AiError.Http(code)
        }
    }

    /** Status code and body; cancelling the coroutine cancels the call. */
    private suspend fun execute(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(AiError.Network)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val body = response.use { it.body?.string().orEmpty() }
                        continuation.resume(response.code to body)
                    } catch (e: IOException) {
                        continuation.resumeWithException(AiError.Network)
                    }
                }
            })
        }
}
