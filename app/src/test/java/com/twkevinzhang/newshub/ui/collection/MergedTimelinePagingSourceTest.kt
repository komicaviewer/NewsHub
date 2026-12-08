package com.twkevinzhang.newshub.ui.collection

import androidx.paging.PagingSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.data.domain.BoardSubscriptionEntity
import com.twkevinzhang.data.domain.BoardSubscriptionRecord
import com.twkevinzhang.data.domain.CanonicalSourceIdentities
import com.twkevinzhang.extension_api.AuthenticationRequiredException
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.SourceIdentity
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardPage
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.Thread
import com.twkevinzhang.extension_api.model.ThreadSummary
import com.twkevinzhang.extension_api.model.ThreadSummaryPage
import com.twkevinzhang.extension_api.model.ThreadSummaryPageRequest

class MergedTimelinePagingSourceTest {
    @Test
    fun authenticationRequired_marks_source_for_a_foreground_notice() = runBlocking {
        val notifiedSourceIds = mutableListOf<String>()
        val source = object : Source {
            override val id = "gamer"
            override val sourceIdentity = identity(id)
            override val name = "Gamer"
            override val language = "zh-TW"
            override val version = 1
            override val iconUrl: String? = null
            override val defaultTimelineImage = ImageQuality.THUMBNAIL
            override val defaultDetailImage = ImageQuality.THUMBNAIL
            override val needsLogin = false

            override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())

            override suspend fun getThreadSummaries(
                board: Board,
                page: Int,
            ): List<ThreadSummary> = throw AuthenticationRequiredException()

            override suspend fun getThread(summary: ThreadSummary): Thread = error("Not used")
        }
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(
                subscription(
                    sourceId = source.id,
                    boardUrl = "https://forum.gamer.com.tw/B.php?bsn=60076",
                    boardName = "場外休息區",
                ),
            ),
            sourceResolver = { source },
            onAuthenticationRequired = notifiedSourceIds::add,
        )

        val result = pagingSource.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false),
        )

        assertEquals(listOf(source.id), notifiedSourceIds)
        assertTrue(result is PagingSource.LoadResult.Error)
        val exception = (result as PagingSource.LoadResult.Error).throwable
        assertTrue(exception is MergedTimelineLoadException)
        assertTrue((exception as MergedTimelineLoadException).failures.single().cause is AuthenticationRequiredException)
    }

    @Test
    fun `a failed source does not hide successful board summaries`() = runBlocking {
        val failures = mutableListOf<SourceLoadFailure>()
        val healthy = source("healthy") { _, _ -> listOf(summary("healthy", "new", 20L)) }
        val unavailable = source("unavailable") { _, _ -> error("offline") }
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(subscription("healthy"), subscription("unavailable")),
            sourceResolver = { id -> if (id == "healthy") healthy else unavailable },
            onAuthenticationRequired = {},
            onSourceLoadFailures = { newFailures -> failures.addAll(newFailures) },
        )

        val result = pagingSource.load(refreshParams())

        assertTrue(result is PagingSource.LoadResult.Page)
        assertEquals(listOf("new"), (result as PagingSource.LoadResult.Page).data.map { it.id })
        assertEquals(listOf("unavailable"), failures.map { it.sourceId })
    }

    @Test
    fun `all failed sources return one paging error with every failure`() = runBlocking {
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(subscription("first"), subscription("second")),
            sourceResolver = { id -> source(id) { _, _ -> error("$id offline") } },
            onAuthenticationRequired = {},
        )

        val result = pagingSource.load(refreshParams())

        assertTrue(result is PagingSource.LoadResult.Error)
        val exception = (result as PagingSource.LoadResult.Error).throwable
        assertTrue(exception is MergedTimelineLoadException)
        assertEquals(2, (exception as MergedTimelineLoadException).failures.size)
    }

    @Test
    fun `an empty successful source still keeps partial load successful`() = runBlocking {
        val healthy = source("healthy") { _, _ -> emptyList() }
        val unavailable = source("unavailable") { _, _ -> error("offline") }
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(subscription("healthy"), subscription("unavailable")),
            sourceResolver = { id -> if (id == "healthy") healthy else unavailable },
            onAuthenticationRequired = {},
        )

        val result = pagingSource.load(refreshParams())

        assertTrue(result is PagingSource.LoadResult.Page)
        assertTrue((result as PagingSource.LoadResult.Page).data.isEmpty())
    }

    @Test
    fun `append forwards the opaque cursor returned by the first page`() = runBlocking {
        val requests = mutableListOf<ThreadSummaryPageRequest>()
        val source = cursorSource("reddit") { request ->
            requests += request
            when (request.pageToken) {
                null -> ThreadSummaryPage(
                    summaries = listOf(summary("reddit", "first", 20L)),
                    nextPageToken = "after=t3_first+a/b",
                )
                "after=t3_first+a/b" -> ThreadSummaryPage(
                    summaries = listOf(summary("reddit", "second", 10L)),
                    nextPageToken = null,
                )
                else -> error("Unexpected cursor: ${request.pageToken}")
            }
        }
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(subscription("reddit")),
            sourceResolver = { source },
            onAuthenticationRequired = {},
        )

        val first = pagingSource.load(refreshParams()) as PagingSource.LoadResult.Page
        val second = pagingSource.load(appendParams(checkNotNull(first.nextKey))) as PagingSource.LoadResult.Page

        assertEquals(listOf(null, "after=t3_first+a/b"), requests.map { it.pageToken })
        assertEquals(listOf("first"), first.data.map { it.id })
        assertEquals(listOf("second"), second.data.map { it.id })
        assertEquals(null, second.nextKey)
    }

    @Test
    fun `append does not request the first page again for a board without a cursor`() = runBlocking {
        val requestsByBoard = mutableMapOf<String, MutableList<String?>>()
        val source = cursorSource("reddit") { request ->
            requestsByBoard.getOrPut(request.board.url) { mutableListOf() } += request.pageToken
            when (request.board.url.substringAfterLast('/')) {
                "exhausted" -> ThreadSummaryPage(
                    summaries = listOf(summary("reddit", "exhausted-first", 30L)),
                    nextPageToken = null,
                )
                "advancing" -> when (request.pageToken) {
                    null -> ThreadSummaryPage(
                        summaries = listOf(summary("reddit", "advancing-first", 20L)),
                        nextPageToken = "next-advancing",
                    )
                    "next-advancing" -> ThreadSummaryPage(
                        summaries = listOf(summary("reddit", "advancing-second", 10L)),
                        nextPageToken = null,
                    )
                    else -> error("Unexpected cursor: ${request.pageToken}")
                }
                else -> error("Unexpected board: ${request.board.url}")
            }
        }
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(
                subscription("reddit", boardUrl = "https://example.com/exhausted"),
                subscription("reddit", boardUrl = "https://example.com/advancing"),
            ),
            sourceResolver = { source },
            onAuthenticationRequired = {},
        )

        val first = pagingSource.load(refreshParams()) as PagingSource.LoadResult.Page
        val second = pagingSource.load(appendParams(checkNotNull(first.nextKey))) as PagingSource.LoadResult.Page

        assertEquals(listOf<String?>(null), requestsByBoard.getValue("https://example.com/exhausted"))
        assertEquals(
            listOf(null, "next-advancing"),
            requestsByBoard.getValue("https://example.com/advancing"),
        )
        assertEquals(listOf("advancing-second"), second.data.map { it.id })
    }

    @Test
    fun `selected feed filters are passed unchanged to every board request`() = runBlocking {
        val requests = mutableListOf<ThreadSummaryPageRequest>()
        val source = cursorSource("reddit") { request ->
            requests += request
            ThreadSummaryPage(emptyList(), nextPageToken = null)
        }
        val selections = mapOf("sort" to "top", "time" to "week")
        val pagingSource = MergedTimelinePagingSource(
            subscriptions = listOf(
                subscription("reddit", boardUrl = "https://example.com/r/android"),
                subscription("reddit", boardUrl = "https://example.com/r/kotlin"),
            ),
            sourceResolver = { source },
            onAuthenticationRequired = {},
            feedFiltersBySource = mapOf("reddit" to selections),
        )

        pagingSource.load(refreshParams())

        assertEquals(2, requests.size)
        assertTrue(requests.all { it.filters == selections })
    }

    @Test
    fun `a board loaded by one timeline is reused by another without a request`() = runBlocking {
        val calls = mutableListOf<String>()
        val cache = TimelinePageCache()
        cachingSource(cache, calls, "first", "second").load(refreshParams())

        val result = cachingSource(cache, calls, "second").load(refreshParams())

        assertEquals(listOf("first", "second"), calls)
        assertEquals(listOf("second"), (result as PagingSource.LoadResult.Page).data.map { it.sourceId })
    }

    @Test
    fun `appended pages are replayed from the cache with their cursor`() = runBlocking {
        val tokens = mutableListOf<String?>()
        val cache = TimelinePageCache()
        val source = cursorSource("reddit") { request ->
            tokens += request.pageToken
            val first = request.pageToken == null
            ThreadSummaryPage(
                summaries = listOf(summary("reddit", if (first) "first" else "second", 1L)),
                nextPageToken = if (first) "next" else null,
            )
        }
        fun timeline() = MergedTimelinePagingSource(
            subscriptions = listOf(subscription("reddit")),
            sourceResolver = { source },
            onAuthenticationRequired = {},
            pageCache = cache,
            sessionEpoch = { "epoch" },
        )
        suspend fun readBothPages(): List<String> {
            val paging = timeline()
            val first = paging.load(refreshParams()) as PagingSource.LoadResult.Page
            val second = paging.load(appendParams(checkNotNull(first.nextKey))) as PagingSource.LoadResult.Page
            return (first.data + second.data).map { it.id }
        }
        readBothPages()

        val replayed = readBothPages()

        assertEquals(listOf(null, "next"), tokens)
        assertEquals(listOf("first", "second"), replayed)
    }

    @Test
    fun `invalidated boards are requested again and other boards stay cached`() = runBlocking {
        val calls = mutableListOf<String>()
        val cache = TimelinePageCache()
        cachingSource(cache, calls, "first", "second").load(refreshParams())

        cache.invalidate(listOf(subscription("first")))
        cachingSource(cache, calls, "first", "second").load(refreshParams())

        assertEquals(listOf("first", "second", "first"), calls)
    }

    @Test
    fun `a failed request is not cached`() = runBlocking {
        var attempts = 0
        val cache = TimelinePageCache()
        val flaky = source("flaky") { _, _ ->
            if (++attempts == 1) error("offline") else listOf(summary("flaky", "ok", 1L))
        }
        fun timeline() = MergedTimelinePagingSource(
            subscriptions = listOf(subscription("flaky")),
            sourceResolver = { flaky },
            onAuthenticationRequired = {},
            pageCache = cache,
            sessionEpoch = { "epoch" },
        )
        timeline().load(refreshParams())

        val retried = timeline().load(refreshParams())

        assertEquals(2, attempts)
        assertTrue(retried is PagingSource.LoadResult.Page)
    }

    @Test
    fun `a new session epoch does not reuse earlier pages`() = runBlocking {
        val calls = mutableListOf<String>()
        val cache = TimelinePageCache()
        cachingSource(cache, calls, "first", epoch = "signed-in").load(refreshParams())

        cachingSource(cache, calls, "first", epoch = "signed-out").load(refreshParams())

        assertEquals(listOf("first", "first"), calls)
    }

    @Test
    fun `a source without an active session is never served from the cache`() = runBlocking {
        val calls = mutableListOf<String>()
        val cache = TimelinePageCache()
        cachingSource(cache, calls, "first", epoch = null).load(refreshParams())

        cachingSource(cache, calls, "first", epoch = null).load(refreshParams())

        assertEquals(listOf("first", "first"), calls)
    }

    @Test
    fun `different feed filters do not share cached pages`() = runBlocking {
        val calls = mutableListOf<String>()
        val cache = TimelinePageCache()
        cachingSource(cache, calls, "first", filters = mapOf("sort" to "new")).load(refreshParams())

        cachingSource(cache, calls, "first", filters = mapOf("sort" to "top")).load(refreshParams())

        assertEquals(listOf("first", "first"), calls)
    }

    private fun cachingSource(
        cache: TimelinePageCache,
        calls: MutableList<String>,
        vararg sourceIds: String,
        epoch: String? = "epoch",
        filters: Map<String, String> = emptyMap(),
    ) = MergedTimelinePagingSource(
        subscriptions = sourceIds.map { subscription(it) },
        sourceResolver = { id ->
            cursorSource(id) {
                calls += id
                ThreadSummaryPage(listOf(summary(id, "$id-thread", 1L)), nextPageToken = null)
            }
        },
        onAuthenticationRequired = {},
        feedFiltersBySource = sourceIds.associateWith { filters },
        pageCache = cache,
        sessionEpoch = { epoch },
    )

    private fun refreshParams() =
        PagingSource.LoadParams.Refresh<Int>(key = null, loadSize = 20, placeholdersEnabled = false)

    private fun appendParams(key: Int) =
        PagingSource.LoadParams.Append(key = key, loadSize = 20, placeholdersEnabled = false)

    private fun subscription(
        sourceId: String,
        boardUrl: String = "https://example.com/$sourceId",
        boardName: String = "$sourceId 看板",
    ): BoardSubscriptionRecord {
        val stored = CanonicalSourceIdentities.fromRuntimeIdentity(identity(sourceId))
        return BoardSubscriptionRecord(
            subscription = BoardSubscriptionEntity(
                id = "subscription-$sourceId",
                collectionId = "collection",
                sourceKey = stored.sourceKey,
                boardUrl = boardUrl,
                boardName = boardName,
                sortOrder = 0,
            ),
            sourceIdentity = stored,
        )
    }

    private fun summary(sourceId: String, id: String, createdAt: Long) = ThreadSummary(
        sourceId = sourceId,
        boardUrl = "https://example.com/$sourceId",
        id = id,
        title = id,
        author = null,
        createdAt = createdAt,
        commentCount = null,
        rawImage = null,
        thumbnail = null,
        previewContent = emptyList(),
    )

    private fun source(
        id: String,
        getSummaries: suspend (Board, Int) -> List<ThreadSummary>,
    ) = object : Source {
        override val id = id
        override val sourceIdentity = identity(id)
        override val name = id
        override val language = "zh-TW"
        override val version = 1
        override val iconUrl: String? = null
        override val defaultTimelineImage = ImageQuality.THUMBNAIL
        override val defaultDetailImage = ImageQuality.THUMBNAIL
        override val needsLogin = false

        override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())

        override suspend fun getThreadSummaries(board: Board, page: Int): List<ThreadSummary> =
            getSummaries(board, page)

        override suspend fun getThread(summary: ThreadSummary): Thread = error("Not used")
    }

    private fun cursorSource(
        id: String,
        getPage: suspend (ThreadSummaryPageRequest) -> ThreadSummaryPage,
    ) = object : Source {
        override val id = id
        override val sourceIdentity = identity(id)
        override val name = id
        override val language = "en"
        override val version = 1
        override val iconUrl: String? = null
        override val defaultTimelineImage = ImageQuality.THUMBNAIL
        override val defaultDetailImage = ImageQuality.THUMBNAIL
        override val needsLogin = false

        override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())

        override suspend fun getThreadSummaries(board: Board, page: Int): List<ThreadSummary> =
            error("Cursor source must use getThreadSummaryPage")

        override suspend fun getThreadSummaryPage(request: ThreadSummaryPageRequest): ThreadSummaryPage =
            getPage(request)

        override suspend fun getThread(summary: ThreadSummary): Thread = error("Not used")
    }

    private fun identity(sourceId: String) = SourceIdentity(
        packageName = "test.$sourceId",
        signerSha256 = "a".repeat(64),
        sourceId = sourceId,
    )
}
