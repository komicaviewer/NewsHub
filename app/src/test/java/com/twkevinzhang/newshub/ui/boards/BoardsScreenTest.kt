package com.twkevinzhang.newshub.ui.boards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.SourceFailure
import com.twkevinzhang.extension_api.SourceFailureCode

class BoardsScreenTest {
    @Test
    fun `group preview keeps original order and appends more after five boards`() {
        val boards = (1..7).map(::board)

        val items = buildBoardGroupItems(boards)

        assertEquals(6, items.size)
        assertEquals(
            boards.take(5),
            items.filterIsInstance<BoardGroupItem.BoardCard>().map { it.board },
        )
        assertTrue(items.last() is BoardGroupItem.More)
    }

    @Test
    fun `group with five or fewer boards does not show more`() {
        val items = buildBoardGroupItems((1..5).map(::board))

        assertEquals(5, items.size)
        assertFalse(items.any { it is BoardGroupItem.More })
    }

    @Test
    fun `empty state distinguishes quarantined extensions from no installed extensions`() {
        assertEquals("尚未安裝任何 Extension", boardsEmptyStateMessage(0))
        assertEquals(
            "已安裝的 Extension 無法通過安全驗證",
            boardsEmptyStateMessage(1),
        )
        assertEquals(
            "已安裝的 Extension 無法通過安全驗證",
            boardsEmptyStateMessage(13),
        )
    }

    @Test
    fun `all failed sources never become the no-extension state`() {
        val failedSource = SourceWithBoards(
            source = testSource(),
            boards = emptyList(),
            loadState = SourceBoardState.Failed(SourceFailure(SourceFailureCode.HOST_POLICY)),
        )

        assertFalse(shouldShowNoExtensions(isLoading = false, sources = listOf(failedSource)))
        assertTrue(shouldShowNoExtensions(isLoading = false, sources = emptyList()))
    }

    @Test
    fun `failure codes use fixed messages and authentication actions`() {
        SourceFailureCode.entries.forEach { code ->
            assertTrue(sourceBoardFailureMessage(code).isNotBlank())
        }
        assertEquals(
            SourceBoardFailureAction.LOGIN,
            sourceBoardFailureAction(SourceFailureCode.AUTH_REQUIRED, supportsLogin = true),
        )
        assertEquals(
            SourceBoardFailureAction.LOGIN,
            sourceBoardFailureAction(SourceFailureCode.AUTH_EXPIRED, supportsLogin = true),
        )
        assertEquals(
            SourceBoardFailureAction.RETRY,
            sourceBoardFailureAction(SourceFailureCode.AUTH_REQUIRED, supportsLogin = false),
        )
        assertEquals(
            SourceBoardFailureAction.RETRY,
            sourceBoardFailureAction(SourceFailureCode.HOST_POLICY, supportsLogin = true),
        )
    }

    @Test
    fun `source header index counts earlier headers status rows and cards`() {
        val sources = listOf(
            SourceWithBoards(testSource("many"), (1..7).map(::board)),
            SourceWithBoards(
                testSource("loading"),
                emptyList(),
                loadState = SourceBoardState.Loading,
            ),
            SourceWithBoards(testSource("few"), (1..2).map(::board)),
        )

        assertEquals(0, sourceHeaderIndex(sources, "many"))
        // header + five cards + "more"
        assertEquals(7, sourceHeaderIndex(sources, "loading"))
        // previous + header + loading row
        assertEquals(9, sourceHeaderIndex(sources, "few"))
        assertNull(sourceHeaderIndex(sources, "uninstalled"))
    }

    private fun testSource(sourceId: String = "failed.source") = object : com.twkevinzhang.extension_api.Source {
        override val id = sourceId
        override val name = "Failed"
        override val language = "zh-TW"
        override val version = 1
        override val iconUrl: String? = null
        override val defaultTimelineImage = ImageQuality.THUMBNAIL
        override val defaultDetailImage = ImageQuality.THUMBNAIL
        override val needsLogin = false
        override suspend fun getBoardPage(request: com.twkevinzhang.extension_api.model.BoardPageRequest) =
            com.twkevinzhang.extension_api.model.BoardPage(emptyList())
        override suspend fun getThreadSummaries(board: Board, page: Int) =
            emptyList<com.twkevinzhang.extension_api.model.ThreadSummary>()
        override suspend fun getThread(summary: com.twkevinzhang.extension_api.model.ThreadSummary) =
            error("not used")
    }

    private fun board(index: Int) = Board(
        sourceId = "source",
        url = "https://example.com/$index",
        name = "Board $index",
    )
}
