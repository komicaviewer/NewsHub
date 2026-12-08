package com.example.newshub.extension

import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.SessionAwareSource
import com.twkevinzhang.extension_api.SourceRuntime
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardCatalogCoverage
import com.twkevinzhang.extension_api.model.BoardCatalogInfo
import com.twkevinzhang.extension_api.model.BoardCatalogMode
import com.twkevinzhang.extension_api.model.BoardPage
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.Thread
import com.twkevinzhang.extension_api.model.ThreadSummary

class ExampleSource internal constructor(
    private val parser: ExampleParser = ExampleParser(),
    private var api: ExampleApi? = null,
) : SessionAwareSource {
    override val id = ExampleParser.SOURCE_ID
    override val name = "Example News"
    override val language = "en"
    override val version = 1
    override val iconUrl: String? = null
    override val defaultTimelineImage = ImageQuality.THUMBNAIL
    override val defaultDetailImage = ImageQuality.THUMBNAIL
    override val needsLogin = false

    override fun onAttach(runtime: SourceRuntime) {
        api = ExampleApi(BrokerNetworkAdapter(runtime.network))
    }

    /**
     * Empty text lists the site's popular boards; other text searches the whole catalog.
     * The page token is opaque to the Host, so it also records the query it belongs to.
     */
    override suspend fun getBoardPage(request: BoardPageRequest): BoardPage {
        require(request.query.categoryId == null) { "Example News has no board categories" }
        val text = request.query.text.trim()
        val offset = request.pageToken?.let { decodeBoardPageToken(it, text) } ?: 0
        val matches = parser.boards(requireApi().boards())
            .filter { text.isEmpty() || it.name.contains(text, ignoreCase = true) }
        val boards = matches.drop(offset).take(request.pageSize)
        val nextOffset = offset + boards.size
        return BoardPage(
            boards = boards,
            nextPageToken = encodeBoardPageToken(nextOffset, text).takeIf { nextOffset < matches.size },
            catalogInfo = BoardCatalogInfo(
                mode = BoardCatalogMode.CATALOG,
                coverage = BoardCatalogCoverage.AVAILABLE,
                contextEpoch = request.contextEpoch,
            ),
        )
    }

    override suspend fun getThreadSummaries(board: Board, page: Int): List<ThreadSummary> {
        require(page > 0) { "page must be 1-based" }
        return parser.summaries(requireApi().summaries(board.url, page), board)
    }

    override suspend fun getThread(summary: ThreadSummary): Thread =
        parser.thread(requireApi().thread(summary.id))

    override suspend fun getWebUrl(summary: ThreadSummary): String =
        "https://www.example.com/thread/${summary.id}"

    private fun requireApi(): ExampleApi = checkNotNull(api) { "Host runtime is not attached" }

    private fun encodeBoardPageToken(offset: Int, text: String) = "$offset:$text"

    private fun decodeBoardPageToken(token: String, text: String): Int {
        val offset = token.substringBefore(':').toIntOrNull()
        require(offset != null && offset > 0 && token.substringAfter(':') == text) {
            "Board page token does not belong to this query"
        }
        return offset
    }
}

class ExampleApi(private val broker: BrokerNetworkAdapter) {
    suspend fun boards(): ByteArray = broker.get("https://api.example.com/v1/boards").body

    suspend fun summaries(boardUrl: String, page: Int): ByteArray {
        val boardId = boardUrl.substringAfterLast('/')
        return broker.get("https://api.example.com/v1/boards/$boardId/threads?page=$page").body
    }

    suspend fun thread(id: String): ByteArray =
        broker.get("https://api.example.com/v1/threads/$id").body
}
