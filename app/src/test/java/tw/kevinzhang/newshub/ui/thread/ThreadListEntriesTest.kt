package tw.kevinzhang.newshub.ui.thread

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.kevinzhang.extension_api.model.Comment
import tw.kevinzhang.extension_api.model.CommentContinuation
import tw.kevinzhang.extension_api.model.Paragraph
import tw.kevinzhang.extension_api.model.Post

class ThreadListEntriesTest {
    @Test
    fun `flattened forest keeps depth-first order and depths`() {
        val rows = flattenCommentForest(
            buildCommentForest(
                comments = listOf(comment("a"), comment("a1", parentId = "a"), comment("b")),
                continuations = listOf(CommentContinuation("more-a", parentId = "a"), CommentContinuation("more")),
            ),
        )

        assertEquals(
            listOf("c\u0000a" to 0, "c\u0000a1" to 1, "m\u0000more-a" to 1, "c\u0000b" to 0, "m\u0000more" to 0),
            rows.map { it.key to it.depth },
        )
    }

    @Test
    fun `every comment becomes its own entry and only the last entry ends the post group`() {
        val first = threaded("p1")
        val second = threaded("p2")
        val entries = buildThreadListEntries(
            posts = listOf(first, second),
            commentStates = mapOf(
                "p1" to CommentUiState(
                    visibleComments = (1..300).map { comment("c$it") },
                    hasMore = false,
                ),
                "p2" to CommentUiState(visibleComments = emptyList(), hasMore = true),
            ),
        )

        val firstGroup = entries.filter { it.post == first }
        assertEquals(301, firstGroup.size)
        assertTrue(firstGroup.first() is ThreadListEntry.PostEntry)
        assertEquals(listOf(true), firstGroup.filter { it.endsGroup }.map { it == firstGroup.last() })

        val secondGroup = entries.filter { it.post == second }
        assertEquals(
            listOf(ThreadListEntry.PostEntry::class, ThreadListEntry.LoadMoreEntry::class),
            secondGroup.map { it::class },
        )
        assertEquals(listOf(false, true), secondGroup.map { it.endsGroup })
        assertEquals(entries.size, entries.map { it.key }.distinct().size)
    }

    private fun threaded(id: String) = ThreadedPost(
        post = Post(
            id = id,
            author = null,
            createdAt = null,
            thumbnail = null,
            content = emptyList(),
            comments = emptyList(),
        ),
        actualDepth = 0,
        visualDepth = 0,
        parentId = null,
    )

    private fun comment(id: String, parentId: String? = null) = Comment(
        id = id,
        author = "tester",
        createdAt = 1L,
        content = listOf(Paragraph.Text(id)),
        parentId = parentId,
    )
}
