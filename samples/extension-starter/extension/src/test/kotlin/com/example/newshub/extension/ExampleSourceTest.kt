package com.example.newshub.extension

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.twkevinzhang.extension_api.AuthState
import com.twkevinzhang.extension_api.AuthenticationSession
import com.twkevinzhang.extension_api.SourceNetwork
import com.twkevinzhang.extension_api.SourceNetworkResponse
import com.twkevinzhang.extension_api.SourceRuntime
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.BoardQuery
import com.twkevinzhang.extension_api.model.Paragraph

/** Drives the Source through a fake Host runtime, the same way NewsHub calls it. */
class ExampleSourceTest {
    private val responses = mapOf(
        "https://api.example.com/v1/boards" to
            """{"boards":[
                {"url":"https://api.example.com/boards/news","name":"News"},
                {"url":"https://api.example.com/boards/games","name":"Games"},
                {"url":"https://api.example.com/boards/gadgets","name":"Gadgets"}
            ]}""",
        "https://api.example.com/v1/boards/news/threads?page=1" to
            """{"threads":[{"id":"42","title":"Hello","preview":"Preview"}]}""",
        "https://api.example.com/v1/threads/42" to
            """{"id":"42","title":"Hello","posts":[{"id":"1","text":"Body"}]}""",
    )

    private val source = ExampleSource().apply { onAttach(FakeRuntime(responses)) }

    @Test
    fun pagesBoardsWithAnOpaqueToken() = runTest {
        val first = source.getBoardPage(BoardPageRequest(pageSize = 2))
        val second = source.getBoardPage(BoardPageRequest(pageToken = first.nextPageToken, pageSize = 2))

        assertEquals(listOf("News", "Games"), first.boards.map { it.name })
        assertEquals(listOf("Gadgets"), second.boards.map { it.name })
        assertNull(second.nextPageToken)
    }

    @Test
    fun searchesTheWholeCatalog() = runTest {
        val page = source.getBoardPage(BoardPageRequest(query = BoardQuery(text = "ga")))

        assertEquals(listOf("Games", "Gadgets"), page.boards.map { it.name })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsATokenFromAnotherQuery() = runTest {
        val token = source.getBoardPage(BoardPageRequest(pageSize = 1)).nextPageToken
        source.getBoardPage(BoardPageRequest(query = BoardQuery(text = "ga"), pageToken = token))
    }

    @Test
    fun loadsSummariesAndThreadThroughTheBroker() = runTest {
        val board = source.getBoardPage(BoardPageRequest()).boards.first()
        val summary = source.getThreadSummaries(board, page = 1).single()
        val thread = source.getThread(summary)

        assertEquals("42", summary.id)
        assertEquals(Paragraph.Text("Body"), thread.posts.single().content.single())
    }

    private class FakeRuntime(responses: Map<String, String>) : SourceRuntime {
        override val network = SourceNetwork { request ->
            val body = checkNotNull(responses[request.url]) { "Unexpected request ${request.url}" }
            SourceNetworkResponse(200, body = body.toByteArray())
        }
        override val authentication = object : AuthenticationSession {
            override val state: StateFlow<AuthState> = MutableStateFlow(AuthState.SignedOut)
            override fun markExpired() = Unit
        }
    }
}
