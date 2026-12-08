package com.twkevinzhang.newshub.ui.collection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.SourceFailure
import com.twkevinzhang.extension_api.SourceFailureCode
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardPage
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.Thread
import com.twkevinzhang.extension_api.model.ThreadSummary

class BoardPickerViewModelTest {
    @Test
    fun selected_counts_use_source_and_url_as_identity() {
        val sources = listOf(
            SourceWithBoards(source("komica"), listOf(board("komica", "same", "Komica"), board("komica", "other", "Other"))),
            SourceWithBoards(source("gamer"), listOf(board("gamer", "same", "Gamer"))),
        )
        val selected = setOf(selectedBoardKey("komica", "same"))

        assertEquals(mapOf("komica" to 1, "gamer" to 0), selectedBoardCountsBySource(sources, selected))
    }

    @Test
    fun state_reports_no_extensions_content_partial_and_total_failure() {
        assertEquals(BoardPickerUiState.NoExtensions, boardPickerUiState(emptyList(), emptyList()))

        val successful = source("success")
        val failing = source("failing")
        val content = boardPickerUiState(
            listOf(successful, failing),
            listOf(
                SourceBoardLoadResult(successful, boards = listOf(board("success", "a", "A"))),
                SourceBoardLoadResult(failing, failure = failure(failing)),
            ),
        ) as BoardPickerUiState.Content
        assertEquals(1, content.sources.single { it.source.id == "success" }.boards.size)
        assertEquals(listOf("failing"), content.failures.map { it.source.id })

        val allFailed = boardPickerUiState(
            listOf(failing),
            listOf(SourceBoardLoadResult(failing, failure = failure(failing))),
        )
        assertTrue(allFailed is BoardPickerUiState.AllSourcesFailed)

        val failedSearch = boardPickerUiState(
            sources = listOf(failing),
            results = listOf(
                SourceBoardLoadResult(failing, failure = failure(failing)),
            ),
            query = "遊戲",
            allowEmptyContent = true,
        )
        assertTrue(failedSearch is BoardPickerUiState.Content)
    }

    @Test
    fun cached_results_remain_content_when_network_fails() {
        val offline = source("offline")
        val state = boardPickerUiState(
            listOf(offline),
            listOf(
                SourceBoardLoadResult(
                    source = offline,
                    boards = listOf(board("offline", "cached", "Cached")),
                    isFromCache = true,
                    failure = failure(offline),
                ),
            ),
        ) as BoardPickerUiState.Content

        assertTrue(state.sources.single().isFromCache)
        assertEquals("Cached", state.sources.single().boards.single().name)
    }

    private fun source(id: String): Source = object : Source {
        override val id = id
        override val name = id
        override val language = "zh-TW"
        override val version = 1
        override val iconUrl: String? = null
        override val defaultTimelineImage = ImageQuality.THUMBNAIL
        override val defaultDetailImage = ImageQuality.THUMBNAIL
        override val needsLogin = false
        override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())
        override suspend fun getThreadSummaries(board: Board, page: Int): List<ThreadSummary> = emptyList()
        override suspend fun getThread(summary: ThreadSummary): Thread = error("Not used")
    }

    private fun board(sourceId: String, url: String, name: String) = Board(sourceId, url, name)

    private fun failure(source: Source) = BoardLoadFailure(
        source,
        SourceFailure(SourceFailureCode.SITE_UNAVAILABLE, operation = "board_page", retryable = true),
    )
}
