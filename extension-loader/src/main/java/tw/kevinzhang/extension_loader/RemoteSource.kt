package tw.kevinzhang.extension_loader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import tw.kevinzhang.extension_api.AuthSpec
import tw.kevinzhang.extension_api.AuthenticatedSource
import tw.kevinzhang.extension_api.BoardWebUrlRequest
import tw.kevinzhang.extension_api.CommentPageRequest
import tw.kevinzhang.extension_api.CommentContinuationRequest
import tw.kevinzhang.extension_api.ExtensionProtocol
import tw.kevinzhang.extension_api.ExtensionWireJson
import tw.kevinzhang.extension_api.IHostBroker
import tw.kevinzhang.extension_api.ISourceCallback
import tw.kevinzhang.extension_api.ISourceService
import tw.kevinzhang.extension_api.PipePayload
import tw.kevinzhang.extension_api.Source
import tw.kevinzhang.extension_api.SourceFailure
import tw.kevinzhang.extension_api.SourceFailureCode
import tw.kevinzhang.extension_api.SourceFailureException
import tw.kevinzhang.extension_api.SourceFailureWire
import tw.kevinzhang.extension_api.SourceIdentity
import tw.kevinzhang.extension_api.SourceRuntimeDescriptor
import tw.kevinzhang.extension_api.ThreadPageRequest
import tw.kevinzhang.extension_api.ThreadSummariesRequest
import tw.kevinzhang.extension_api.WebUrlRequest
import tw.kevinzhang.extension_api.WebLoginUserAgentProvider
import tw.kevinzhang.extension_api.model.Board
import tw.kevinzhang.extension_api.model.BoardCategory
import tw.kevinzhang.extension_api.model.BoardPage
import tw.kevinzhang.extension_api.model.BoardPageRequest
import tw.kevinzhang.extension_api.model.CommentPage
import tw.kevinzhang.extension_api.model.Post
import tw.kevinzhang.extension_api.model.CommentContinuation
import tw.kevinzhang.extension_api.model.Thread
import tw.kevinzhang.extension_api.model.ThreadPage
import tw.kevinzhang.extension_api.model.ThreadSummary
import tw.kevinzhang.extension_api.model.ThreadFeedFilter
import tw.kevinzhang.extension_api.model.ThreadSummaryPage
import tw.kevinzhang.extension_api.model.ThreadSummaryPageRequest
import tw.kevinzhang.extension_api.model.WebPageRequest
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class RemoteSourceConnection(
    context: Context,
    descriptor: ExtensionDescriptor,
    private val onUnexpectedDisconnect: () -> Unit,
) : ServiceConnection {
    private val appContext = context.applicationContext
    private val component = ComponentName(descriptor.packageName, descriptor.serviceClassName)
    private val service = MutableStateFlow<ISourceService?>(null)
    private var bound = false
    private val requestIds = AtomicLong()

    fun bind(): Boolean {
        if (bound) return true
        bound = appContext.bindService(
            Intent(ExtensionProtocol.SERVICE_ACTION).setComponent(component),
            this,
            Context.BIND_AUTO_CREATE,
        )
        return bound
    }

    // A TimeoutCancellationException is a CancellationException: callers that treat cancellation
    // as "the user gave up" would otherwise swallow it and wait forever.
    suspend fun awaitService(): ISourceService = try {
        withTimeout(ExtensionProtocol.REQUEST_TIMEOUT_MS) {
            service.filterNotNull().first()
        }
    } catch (_: TimeoutCancellationException) {
        throw SourceFailureException(
            SourceFailure(SourceFailureCode.TIMED_OUT, operation = "connect", retryable = true),
        )
    }

    suspend inline fun <reified Request, reified Response> call(
        operation: Int,
        request: Request,
        broker: IHostBroker,
        maxResultBytes: Int = ExtensionProtocol.MAX_RESULT_BYTES,
    ): Response {
        val requestId = requestIds.incrementAndGet()
        val remoteService = awaitService()
        val requestJson = ExtensionWireJson.encode(request)
        require(requestJson.toByteArray(Charsets.UTF_8).size <= ExtensionProtocol.MAX_CONTROL_BYTES) {
            "Extension request is too large"
        }
        val pipe = PipePayload.writeUtf8(requestJson)
        return try {
            try {
                withTimeout(ExtensionProtocol.REQUEST_TIMEOUT_MS) {
                    suspendCancellableCoroutine { continuation ->
                        val callback = object : ISourceCallback.Stub() {
                            override fun onResult(id: Long, status: Int, payload: ParcelFileDescriptor) {
                                if (id != requestId || !continuation.isActive) {
                                    runCatching { payload.close() }
                                    return
                                }
                                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                                    runCatching {
                                        val result = PipePayload.readUtf8(payload, maxResultBytes)
                                        when (status) {
                                            ExtensionProtocol.STATUS_OK -> ExtensionWireJson.decode<Response>(result)
                                            ExtensionProtocol.STATUS_SOURCE_FAILURE ->
                                                throw SourceFailureException(SourceFailureWire.decode(result))
                                            ExtensionProtocol.STATUS_PAYLOAD_TOO_LARGE -> throw SourceFailureException(
                                                SourceFailure(SourceFailureCode.PAYLOAD_TOO_LARGE),
                                            )
                                            ExtensionProtocol.STATUS_CANCELLED ->
                                                throw kotlinx.coroutines.CancellationException("cancelled")
                                            ExtensionProtocol.STATUS_INVALID_REQUEST -> throw SourceFailureException(
                                                SourceFailure(SourceFailureCode.INVALID_REQUEST),
                                            )
                                            else -> throw SourceFailureException(
                                                SourceFailure(SourceFailureCode.EXTENSION_RUNTIME),
                                            )
                                        }
                                    }.onSuccess(continuation::resume)
                                        .onFailure(continuation::resumeWithException)
                                }
                            }
                        }
                        continuation.invokeOnCancellation { runCatching { remoteService.cancel(requestId) } }
                        runCatching { remoteService.execute(requestId, operation, pipe, callback, broker) }
                            .onFailure(continuation::resumeWithException)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                throw SourceFailureException(
                    SourceFailure(
                        SourceFailureCode.TIMED_OUT,
                        operation = remoteOperationName(operation),
                        retryable = true,
                    ),
                )
            }
        } finally {
            runCatching { pipe.close() }
        }
    }

    suspend fun runtimeDescriptor(broker: IHostBroker): SourceRuntimeDescriptor =
        call<Unit, SourceRuntimeDescriptor>(
            ExtensionProtocol.OP_RUNTIME_DESCRIPTOR,
            Unit,
            broker,
            ExtensionProtocol.MAX_DESCRIPTOR_BYTES,
        )

    fun close() {
        service.value?.close()
        service.value = null
        if (bound) runCatching { appContext.unbindService(this) }
        bound = false
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        service.value = ISourceService.Stub.asInterface(binder)
    }

    // Only the isolated process died: the binding stays alive and Android restarts the same
    // component from the same APK. Revoking here would strand the rebound service without a
    // broker. A package change kills the binding and reaches onBindingDied instead.
    override fun onServiceDisconnected(name: ComponentName) {
        service.value = null
    }

    override fun onBindingDied(name: ComponentName) {
        service.value = null
        bound = false
        onUnexpectedDisconnect()
    }

    override fun onNullBinding(name: ComponentName) {
        service.value = null
        onUnexpectedDisconnect()
    }
}

internal open class RemoteSource(
    protected val descriptor: ExtensionDescriptor,
    protected val runtimeDescriptor: ValidatedSourceRuntimeDescriptor,
    final override val sourceIdentity: SourceIdentity,
    private val connection: RemoteSourceConnection,
    private val broker: IHostBroker,
) : Source {
    final override val id: String = descriptor.sourceId
    final override val name: String = descriptor.name
    final override val language: String = descriptor.lang
    final override val version: Int = runtimeDescriptor.sourceVersion
    final override val iconUrl: String? = runtimeDescriptor.iconUrl
    final override val supportsCommentPagination: Boolean = runtimeDescriptor.supportsCommentPagination
    final override val alwaysUseRawImage: Boolean = runtimeDescriptor.alwaysUseRawImage
    final override val needsLogin: Boolean = runtimeDescriptor.needsLogin

    override suspend fun getBoardCategories(): List<BoardCategory> =
        call(ExtensionProtocol.OP_BOARD_CATEGORIES, Unit)

    override suspend fun getBoardPage(request: BoardPageRequest): BoardPage =
        call(ExtensionProtocol.OP_BOARD_PAGE, request)

    override suspend fun getThreadSummaries(board: Board, page: Int): List<ThreadSummary> =
        call<ThreadSummariesRequest, List<ThreadSummary>>(
            ExtensionProtocol.OP_THREAD_SUMMARIES,
            ThreadSummariesRequest(board, page),
        )

    override suspend fun getThreadFeedFilters(board: Board): List<ThreadFeedFilter> =
        if (runtimeDescriptor.supportsThreadSummaryPages) {
            call(ExtensionProtocol.OP_THREAD_FEED_FILTERS, board)
        } else {
            emptyList()
        }

    override suspend fun getThreadSummaryPage(request: ThreadSummaryPageRequest): ThreadSummaryPage =
        if (runtimeDescriptor.supportsThreadSummaryPages) {
            call<ThreadSummaryPageRequest, ThreadSummaryPage>(
                ExtensionProtocol.OP_THREAD_SUMMARY_PAGE,
                request,
            )
        } else {
            super<Source>.getThreadSummaryPage(request)
        }

    override suspend fun getThread(summary: ThreadSummary): Thread =
        call<ThreadSummary, Thread>(ExtensionProtocol.OP_THREAD, summary).let { thread ->
            thread.copy(posts = thread.posts.map(::withoutRawHtml))
        }

    override suspend fun getThreadPage(summary: ThreadSummary, pageToken: String?): ThreadPage =
        call<ThreadPageRequest, ThreadPage>(
            ExtensionProtocol.OP_THREAD_PAGE,
            ThreadPageRequest(summary, pageToken),
        ).let { page -> page.copy(posts = page.posts.map(::withoutRawHtml)) }

    override suspend fun getComments(post: Post, page: Int): CommentPage =
        call<CommentPageRequest, CommentPage>(
            ExtensionProtocol.OP_COMMENTS,
            CommentPageRequest(post, page),
        )

    override suspend fun getCommentContinuation(
        post: Post,
        continuation: CommentContinuation,
    ): CommentPage =
        call<CommentContinuationRequest, CommentPage>(
            ExtensionProtocol.OP_COMMENT_CONTINUATION,
            CommentContinuationRequest(post, continuation),
        )

    override suspend fun getWebUrl(summary: ThreadSummary): String? =
        call<WebUrlRequest, String?>(ExtensionProtocol.OP_WEB_URL, WebUrlRequest(summary))

    /** Extensions built before this operation fall back to the thread URL. */
    override suspend fun getWebPageRequest(summary: ThreadSummary): WebPageRequest? =
        try {
            call<WebUrlRequest, WebPageRequest?>(ExtensionProtocol.OP_WEB_PAGE_REQUEST, WebUrlRequest(summary))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            call<WebUrlRequest, String?>(ExtensionProtocol.OP_WEB_URL, WebUrlRequest(summary))
                ?.let { WebPageRequest(it) }
        }

    override suspend fun getBoardWebUrl(board: Board): String? =
        call<BoardWebUrlRequest, String?>(ExtensionProtocol.OP_BOARD_WEB_URL, BoardWebUrlRequest(board))

    protected suspend inline fun <reified Request, reified Response> call(
        operation: Int,
        request: Request,
    ): Response = connection.call(operation, request, broker)

    private fun withoutRawHtml(post: Post): Post = post.copy(rawHtml = null)
}

private fun remoteOperationName(operation: Int): String = when (operation) {
    ExtensionProtocol.OP_BOARD_CATEGORIES -> "board_categories"
    ExtensionProtocol.OP_BOARD_PAGE -> "board_page"
    ExtensionProtocol.OP_THREAD_SUMMARIES -> "thread_summaries"
    ExtensionProtocol.OP_THREAD -> "thread"
    ExtensionProtocol.OP_THREAD_PAGE -> "thread_page"
    ExtensionProtocol.OP_COMMENTS -> "comments"
    ExtensionProtocol.OP_WEB_URL -> "web_url"
    ExtensionProtocol.OP_WEB_PAGE_REQUEST -> "web_page_request"
    ExtensionProtocol.OP_VALIDATE_SESSION -> "validate_session"
    ExtensionProtocol.OP_BOARD_WEB_URL -> "board_web_url"
    ExtensionProtocol.OP_RUNTIME_DESCRIPTOR -> "runtime_descriptor"
    ExtensionProtocol.OP_THREAD_FEED_FILTERS -> "thread_feed_filters"
    ExtensionProtocol.OP_THREAD_SUMMARY_PAGE -> "thread_summary_page"
    ExtensionProtocol.OP_COMMENT_CONTINUATION -> "comment_continuation"
    else -> "unknown"
}

internal open class RemoteAuthenticatedSource(
    descriptor: ExtensionDescriptor,
    runtimeDescriptor: ValidatedSourceRuntimeDescriptor,
    sourceIdentity: SourceIdentity,
    connection: RemoteSourceConnection,
    broker: IHostBroker,
) : RemoteSource(
    descriptor,
    runtimeDescriptor,
    sourceIdentity,
    connection,
    broker,
), AuthenticatedSource {
    final override val authSpec: AuthSpec = requireNotNull(runtimeDescriptor.authSpec)

    override suspend fun validateSession(): Boolean =
        call<Unit, Boolean>(ExtensionProtocol.OP_VALIDATE_SESSION, Unit)
}

internal class RemoteAuthenticatedSourceWithUserAgent(
    descriptor: ExtensionDescriptor,
    runtimeDescriptor: ValidatedSourceRuntimeDescriptor,
    sourceIdentity: SourceIdentity,
    connection: RemoteSourceConnection,
    broker: IHostBroker,
) : RemoteAuthenticatedSource(
    descriptor,
    runtimeDescriptor,
    sourceIdentity,
    connection,
    broker,
), WebLoginUserAgentProvider {
    override val webLoginUserAgent: String = requireNotNull(runtimeDescriptor.webLoginUserAgent)
}
