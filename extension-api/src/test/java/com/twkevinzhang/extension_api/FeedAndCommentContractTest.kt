package com.twkevinzhang.extension_api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.Comment
import com.twkevinzhang.extension_api.model.CommentContinuation
import com.twkevinzhang.extension_api.model.CommentPage
import com.twkevinzhang.extension_api.model.CommentReaction
import com.twkevinzhang.extension_api.model.CommentSide
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.extension_api.model.ThreadFeedFilter
import com.twkevinzhang.extension_api.model.ThreadFeedFilterOption
import com.twkevinzhang.extension_api.model.ThreadSummaryPageRequest

class FeedAndCommentContractTest {
    @Test fun `feed filter dimensions and opaque cursor round trip on the wire`() {
        val request = ThreadSummaryPageRequest(
            board = Board("reddit", "https://reddit.com/r/androiddev", "AndroidDev", null),
            filters = mapOf("sort" to "top", "time" to "week"),
            pageToken = "opaque-after-token",
            pageSize = 50,
        )

        assertEquals(
            request,
            ExtensionWireJson.decode<ThreadSummaryPageRequest>(ExtensionWireJson.encode(request)),
        )
    }

    @Test fun `feed dimensions require a declared unique default`() {
        val options = listOf(
            ThreadFeedFilterOption("hot", "Hot"),
            ThreadFeedFilterOption("new", "New"),
        )
        val filter = ThreadFeedFilter("sort", "Sort", options, "hot")
        assertEquals("hot", filter.defaultOptionId)

        assertInvalid { ThreadFeedFilter("sort", "Sort", options, "top") }
        assertInvalid { ThreadFeedFilter("sort", "Sort", options + options.first(), "hot") }
    }

    @Test fun `nested comment parent and continuation round trip on the wire`() {
        val page = CommentPage(
            comments = listOf(Comment("child", "reader", 123L, emptyList(), parentId = "parent")),
            continuations = listOf(CommentContinuation("opaque-more-token", "parent", 17)),
        )

        val decoded: CommentPage = ExtensionWireJson.decode(ExtensionWireJson.encode(page))
        assertEquals("parent", decoded.comments.single().parentId)
        assertEquals("opaque-more-token", decoded.continuations.single().token)
    }

    @Test fun `continuation anchor and side survive the wire`() {
        val page = CommentPage(
            comments = emptyList(),
            continuations = listOf(
                CommentContinuation("t", parentId = "p", anchorCommentId = "c7", side = CommentSide.BEFORE),
            ),
        )

        val decoded = ExtensionWireJson.decode<CommentPage>(ExtensionWireJson.encode(page))
        assertEquals("c7", decoded.continuations.single().anchorCommentId)
        assertEquals(CommentSide.BEFORE, decoded.continuations.single().side)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blank anchor is rejected`() {
        CommentContinuation("t", anchorCommentId = " ")
    }

    @Test fun `comment reaction round trips and stays absent for older extensions`() {
        val comment = Comment("push", "reader", 123L, emptyList(), reaction = CommentReaction.DOWN)

        val encoded = ExtensionWireJson.encode(comment)
        assertEquals(CommentReaction.DOWN, ExtensionWireJson.decode<Comment>(encoded).reaction)

        val legacy: Comment = ExtensionWireJson.decode(encoded.replace(""","reaction":"DOWN"""", ""))
        assertEquals(null, legacy.reaction)
    }

    @Test fun `post comment continuations round trip and stay absent for older extensions`() {
        val post = Post(
            id = "1",
            author = null,
            createdAt = null,
            thumbnail = null,
            content = emptyList(),
            comments = listOf(Comment("latest", "reader", 123L, emptyList())),
            commentContinuations = listOf(CommentContinuation("older", remainingCount = 115)),
        )

        val decoded: Post = ExtensionWireJson.decode(ExtensionWireJson.encode(post))
        assertEquals(post, decoded)

        val legacy: Post = ExtensionWireJson.decode(
            ExtensionWireJson.encode(post).replace(Regex(""",\"commentContinuations\":\[.*?\]"""), ""),
        )
        assertEquals(null, legacy.commentContinuations)
        assertEquals("latest", legacy.comments.single().id)
    }

    private fun assertInvalid(block: () -> Unit) {
        assertTrue(runCatching(block).isFailure)
    }
}
