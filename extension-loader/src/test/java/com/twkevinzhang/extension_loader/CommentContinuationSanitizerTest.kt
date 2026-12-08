package com.twkevinzhang.extension_loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.twkevinzhang.extension_api.ExtensionWireJson
import com.twkevinzhang.extension_api.model.CommentPage
import com.twkevinzhang.extension_api.model.CommentSide

class CommentContinuationSanitizerTest {
    @Test fun `sanitize fills missing side and drops invalid entries`() {
        val raw = """{"comments":[],"continuations":[
            {"token":"a"},
            {"token":"b","anchorCommentId":" ","side":"BEFORE"},
            {"token":" "},
            {"token":"c","remainingCount":-1},
            {"token":"d","parentId":""}]}"""

        val result = ExtensionWireJson.decode<CommentPage>(raw).continuations.sanitized()

        assertEquals(listOf("a", "b"), result.map { it.token })
        assertEquals(CommentSide.AFTER, result[0].side)
        assertNull(result[1].anchorCommentId)
        assertEquals(CommentSide.BEFORE, result[1].side)
    }

    @Test fun `sanitize drops oversized tokens and keeps order`() {
        val huge = "x".repeat(16 * 1024 + 1)
        val raw = """{"comments":[],"continuations":[
            {"token":"z","side":"AFTER","anchorCommentId":"c1"},
            {"token":"$huge"},
            {"token":"y","side":"BEFORE"}]}"""

        val result = ExtensionWireJson.decode<CommentPage>(raw).continuations.sanitized()

        assertEquals(listOf("z", "y"), result.map { it.token })
        assertEquals("c1", result[0].anchorCommentId)
    }

    @Test fun `comments drop null entries and missing ids`() {
        val raw = """{"comments":[{"id":"c1","content":[]},null,{"content":[]}]}"""

        val result = ExtensionWireJson.decode<CommentPage>(raw).comments.sanitizedComments()

        assertEquals(listOf("c1"), result.map { it.id })
    }

    @Test fun `missing comment list becomes empty`() {
        val page = ExtensionWireJson.decode<CommentPage>("""{}""")

        assertEquals(emptyList<Any>(), page.comments.sanitizedComments())
    }
}
