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
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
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
        send(request(config, "/v1/models")) { body ->
            parse(body) { json ->
                json.getAsJsonArray("data").map { it.asJsonObject.getAsJsonPrimitive("id").asString }
            }
        }

    suspend fun complete(config: AiConfig, prompt: String): String =
        send(chat(config, prompt, stream = false)) { body -> parse(body, ::replyOf) }

    /**
     * Like [complete], handing over each piece of the reply as it arrives, on the caller's context.
     * Cancelling drops the connection. A server that ignores the stream flag delivers one piece.
     */
    suspend fun stream(config: AiConfig, prompt: String, onDelta: (String) -> Unit): String = supervisorScope {
        val deltas = Channel<String>(Channel.UNLIMITED)
        val reply = async {
            try {
                send(chat(config, prompt, stream = true), { readStream(it) { delta -> deltas.trySend(delta) } }) { it }
            } finally {
                deltas.close()
            }
        }
        for (delta in deltas) onDelta(delta)
        reply.await()
    }

    private fun chat(config: AiConfig, prompt: String, stream: Boolean): Request {
        val message = JsonObject().apply {
            addProperty("role", "user")
            addProperty("content", prompt)
        }
        val body = JsonObject().apply {
            addProperty("model", config.model)
            add("messages", JsonArray().apply { add(message) })
            addProperty("stream", stream)
        }
        return request(config, "/v1/chat/completions")
            .newBuilder()
            .post(oneShot(body.toString().toRequestBody("application/json".toMediaType())))
            .build()
    }

    private fun replyOf(json: JsonObject): String {
        val content = json.getAsJsonArray("choices")[0].asJsonObject
            .getAsJsonObject("message")
            .getAsJsonPrimitive("content")
            .asString
        require(content.isNotBlank())
        return content
    }

    /** The whole reply; a stream that ends without saying so was cut off. */
    private fun readStream(response: Response, onDelta: (String) -> Unit): String {
        val body = response.body ?: throw AiError.BadResponse
        if (body.contentType()?.subtype != "event-stream") {
            return parse(body.string(), ::replyOf).also(onDelta)
        }
        val reply = StringBuilder()
        var finished = false
        while (!finished) {
            val line = body.source().readUtf8Line() ?: break
            if (!line.startsWith("data:")) continue
            val data = line.removePrefix("data:").trim()
            if (data == "[DONE]") {
                finished = true
                break
            }
            parse(data) { json ->
                val choice = json.getAsJsonArray("choices").firstOrNull()?.asJsonObject ?: return@parse
                val delta = choice.get("delta")?.asJsonObject?.get("content")
                if (delta != null && !delta.isJsonNull) {
                    reply.append(delta.asString)
                    onDelta(delta.asString)
                }
                if (choice.get("finish_reason")?.isJsonNull == false) finished = true
            }
        }
        if (!finished) throw AiError.Network
        if (reply.isBlank()) throw AiError.BadResponse
        return reply.toString()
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

    private fun <T> parse(body: String, read: (JsonObject) -> T): T =
        runCatching { read(JsonParser.parseString(body).asJsonObject) }
            .getOrElse { throw AiError.BadResponse }

    private suspend fun <T> send(request: Request, parse: (String) -> T): T =
        send(request, { it.body?.string().orEmpty() }, parse)

    /** One request at a time, including the rate-limit back-off. [read] only sees a successful response. */
    private suspend fun <T> send(request: Request, read: (Response) -> String, parse: (String) -> T): T = mutex.withLock {
        var retries = 0
        var result = execute(request, read)
        while (result.first == 429 && retries < MAX_RATE_LIMIT_RETRIES) {
            delay(RATE_LIMIT_DELAY_MILLIS)
            retries++
            result = execute(request, read)
        }
        val (code, body) = result
        when (code) {
            in 200..299 -> parse(body)
            in 300..399, 401, 403 -> throw AiError.Auth
            429 -> throw AiError.RateLimited
            else -> throw AiError.Http(code)
        }
    }

    /** Status code and body; cancelling the coroutine cancels the call. */
    private suspend fun execute(request: Request, read: (Response) -> String): Pair<Int, String> =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(AiError.Network)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val body = response.use { if (it.isSuccessful) read(it) else "" }
                        continuation.resume(response.code to body)
                    } catch (e: AiError) {
                        continuation.resumeWithException(e)
                    } catch (e: IOException) {
                        continuation.resumeWithException(AiError.Network)
                    }
                }
            })
        }
}
