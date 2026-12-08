package com.twkevinzhang.newshub.ui.thread

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.model.Comment
import com.twkevinzhang.extension_api.model.CommentContinuation
import com.twkevinzhang.extension_api.model.CommentPage
import com.twkevinzhang.extension_api.model.CommentSide
import com.twkevinzhang.extension_api.model.Paragraph

class ThreadCommentContinuationTest {
    @Test
    fun `forest preserves nested order and attaches continuation to its parent`() {
        val forest = buildCommentForest(
            comments = listOf(
                comment("root"),
                comment("child", parentId = "root"),
                comment("grandchild", parentId = "child"),
            ),
            continuations = listOf(CommentContinuation("more-child", parentId = "child", remainingCount = 2)),
        )

        val root = forest.single() as CommentForestItem.Node
        val child = root.children.single() as CommentForestItem.Node
        assertEquals("root", root.comment.id)
        assertEquals("child", child.comment.id)
        assertEquals("grandchild", (child.children[0] as CommentForestItem.Node).comment.id)
        assertEquals("more-child", (child.children[1] as CommentForestItem.More).continuation.token)
    }

    @Test
    fun `forest keeps missing parents and cycles visible exactly once`() {
        val forest = buildCommentForest(
            comments = listOf(
                comment("orphan", parentId = "missing"),
                comment("a", parentId = "b"),
                comment("b", parentId = "a"),
            ),
            continuations = listOf(CommentContinuation("missing-branch", parentId = "missing")),
        )

        val ids = forest.flatMap(::commentIds)
        assertEquals(listOf("orphan", "a", "b"), ids)
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(forest.any { it is CommentForestItem.More && it.continuation.token == "missing-branch" })
    }

    @Test
    fun `continuation merge replaces loaded token and deduplicates replayed results`() {
        val merged = mergeCommentContinuation(
            currentComments = listOf(comment("root")),
            currentContinuations = listOf(
                CommentContinuation("loaded", parentId = "root"),
                CommentContinuation("untouched"),
            ),
            loaded = CommentContinuation("loaded", parentId = "root"),
            result = CommentPage(
                comments = listOf(comment("root"), comment("child", parentId = "root")),
                continuations = listOf(
                    CommentContinuation("next", parentId = "child"),
                    CommentContinuation("untouched"),
                ),
            ),
        )

        assertEquals(listOf("root", "child"), merged.comments.map(Comment::id))
        assertEquals(listOf("next", "untouched"), merged.continuations.map(CommentContinuation::token))
        assertFalse(merged.continuations.any { it.token == "loaded" })
    }

    @Test
    fun `root BEFORE inserts ahead of first root`() {
        val merged = merge(listOf(comment("c5"), comment("c6")), before(), listOf(comment("c3"), comment("c4")))
        assertEquals(listOf("c3", "c4", "c5", "c6"), merged.comments.map(Comment::id))
    }

    @Test
    fun `root AFTER appends after last root`() {
        val merged = merge(listOf(comment("c1"), comment("c2")), after(), listOf(comment("c3")))
        assertEquals(listOf("c1", "c2", "c3"), merged.comments.map(Comment::id))
    }

    @Test
    fun `anchored AFTER fills a middle gap`() {
        val merged = merge(
            listOf(comment("c1"), comment("c2"), comment("c9")),
            after(anchor = "c2"),
            listOf(comment("c3"), comment("c4")),
        )
        assertEquals(listOf("c1", "c2", "c3", "c4", "c9"), merged.comments.map(Comment::id))
    }

    @Test
    fun `anchored BEFORE inserts right before anchor`() {
        val merged = merge(listOf(comment("c1"), comment("c9")), before(anchor = "c9"), listOf(comment("c8")))
        assertEquals(listOf("c1", "c8", "c9"), merged.comments.map(Comment::id))
    }

    @Test
    fun `nested BEFORE inserts ahead of first sibling`() {
        val merged = merge(
            listOf(comment("p"), comment("r2", "p"), comment("r3", "p")),
            before(parent = "p"),
            listOf(comment("r1", "p")),
        )
        assertEquals(listOf("p", "r1", "r2", "r3"), merged.comments.map(Comment::id))
    }

    @Test
    fun `anchor missing degrades to level edge`() {
        val merged = merge(listOf(comment("c1"), comment("c2")), after(anchor = "gone"), listOf(comment("c3")))
        assertEquals(listOf("c1", "c2", "c3"), merged.comments.map(Comment::id))
    }

    @Test
    fun `anchor in another level degrades`() {
        val merged = merge(
            listOf(comment("p"), comment("r1", "p"), comment("c2")),
            after(anchor = "r1"),
            listOf(comment("c3")),
        )
        assertEquals(listOf("p", "r1", "c2", "c3"), merged.comments.map(Comment::id))
    }

    @Test
    fun `continuation under a missing parent acts as root`() {
        val merged = merge(listOf(comment("c2"), comment("c3")), before(parent = "gone"), listOf(comment("c1")))
        assertEquals(listOf("c1", "c2", "c3"), merged.comments.map(Comment::id))
    }

    @Test
    fun `replayed comments keep original position`() {
        val merged = merge(listOf(comment("c2"), comment("c3")), before(), listOf(comment("c1"), comment("c2")))
        assertEquals(listOf("c1", "c2", "c3"), merged.comments.map(Comment::id))
    }

    @Test
    fun `loaded token replaced by returned continuations`() {
        val loaded = before()
        val merged = mergeCommentContinuation(
            currentComments = listOf(comment("c5")),
            currentContinuations = listOf(loaded),
            loaded = loaded,
            result = CommentPage(listOf(comment("c4")), listOf(CommentContinuation("older", side = CommentSide.BEFORE))),
        )
        assertEquals(listOf("older"), merged.continuations.map(CommentContinuation::token))
    }

    @Test
    fun `root BEFORE continuation renders above first root`() {
        val forest = buildCommentForest(
            listOf(comment("c5"), comment("c6")),
            listOf(CommentContinuation("t", side = CommentSide.BEFORE)),
        )
        assertEquals(listOf("+t", "c5", "c6"), forest.map(::label))
    }

    @Test
    fun `anchored AFTER renders after anchor subtree`() {
        val forest = buildCommentForest(
            listOf(comment("c1"), comment("c2"), comment("r1", "c2"), comment("c9")),
            listOf(CommentContinuation("t", anchorCommentId = "c2")),
        )
        assertEquals(listOf("c1", "c2", "+t", "c9"), forest.map(::label))
        assertEquals(listOf("r1"), (forest[1] as CommentForestItem.Node).children.map(::label))
    }

    @Test
    fun `anchored BEFORE renders right above anchor`() {
        val forest = buildCommentForest(
            listOf(comment("c1"), comment("c9")),
            listOf(CommentContinuation("t", anchorCommentId = "c9", side = CommentSide.BEFORE)),
        )
        assertEquals(listOf("c1", "+t", "c9"), forest.map(::label))
    }

    @Test
    fun `nested BEFORE renders above first reply`() {
        val forest = buildCommentForest(
            listOf(comment("p"), comment("r2", "p")),
            listOf(CommentContinuation("t", parentId = "p", side = CommentSide.BEFORE)),
        )
        assertEquals(listOf("+t", "r2"), (forest.single() as CommentForestItem.Node).children.map(::label))
    }

    @Test
    fun `missing anchor degrades to level edge`() {
        val forest = buildCommentForest(
            listOf(comment("c1"), comment("c2")),
            listOf(
                CommentContinuation("a", anchorCommentId = "gone"),
                CommentContinuation("b", anchorCommentId = "gone", side = CommentSide.BEFORE),
            ),
        )
        assertEquals(listOf("+b", "c1", "c2", "+a"), forest.map(::label))
    }

    @Test
    fun `multiple continuations at same spot keep source order`() {
        val forest = buildCommentForest(
            listOf(comment("c1")),
            listOf(
                CommentContinuation("x", anchorCommentId = "c1"),
                CommentContinuation("y", anchorCommentId = "c1"),
                CommentContinuation("z"),
            ),
        )
        assertEquals(listOf("c1", "+x", "+y", "+z"), forest.map(::label))
    }

    @Test
    fun `empty level keeps BEFORE ahead of AFTER`() {
        val forest = buildCommentForest(
            emptyList(),
            listOf(CommentContinuation("a"), CommentContinuation("b", side = CommentSide.BEFORE)),
        )
        assertEquals(listOf("+b", "+a"), forest.map(::label))
    }

    @Test
    fun `labels follow side and level`() {
        assertEquals(
            "載入較早留言（12）",
            continuationLabel(CommentContinuation("t", remainingCount = 12, side = CommentSide.BEFORE), isRoot = true),
        )
        assertEquals("載入較新留言", continuationLabel(CommentContinuation("t"), isRoot = true))
        assertEquals(
            "載入較早回覆",
            continuationLabel(CommentContinuation("t", parentId = "p", side = CommentSide.BEFORE), isRoot = false),
        )
        assertEquals(
            "載入更多回覆（3）",
            continuationLabel(CommentContinuation("t", parentId = "p", remainingCount = 3), isRoot = false),
        )
    }

    private fun label(item: CommentForestItem): String = when (item) {
        is CommentForestItem.More -> "+" + item.continuation.token
        is CommentForestItem.Node -> item.comment.id
    }

    @Test
    fun `returned continuations take the loaded one's place in source order`() {
        val a = CommentContinuation("a", side = CommentSide.BEFORE)
        val b = CommentContinuation("b", side = CommentSide.BEFORE)
        val merged = mergeCommentContinuation(
            currentComments = listOf(comment("c5")),
            currentContinuations = listOf(a, b),
            loaded = a,
            result = CommentPage(listOf(comment("c4")), listOf(CommentContinuation("a2", side = CommentSide.BEFORE))),
        )
        assertEquals(listOf("a2", "b"), merged.continuations.map(CommentContinuation::token))
    }

    private fun before(anchor: String? = null, parent: String? = null) =
        CommentContinuation("loaded", parentId = parent, anchorCommentId = anchor, side = CommentSide.BEFORE)

    private fun after(anchor: String? = null, parent: String? = null) =
        CommentContinuation("loaded", parentId = parent, anchorCommentId = anchor, side = CommentSide.AFTER)

    private fun merge(current: List<Comment>, loaded: CommentContinuation, loadedComments: List<Comment>) =
        mergeCommentContinuation(
            currentComments = current,
            currentContinuations = listOf(loaded),
            loaded = loaded,
            result = CommentPage(loadedComments),
        )

    private fun comment(id: String, parentId: String? = null) = Comment(
        id = id,
        author = "tester",
        createdAt = 1L,
        content = listOf(Paragraph.Text(id)),
        parentId = parentId,
    )

    private fun commentIds(item: CommentForestItem): List<String> = when (item) {
        is CommentForestItem.More -> emptyList()
        is CommentForestItem.Node -> listOf(item.comment.id) + item.children.flatMap(::commentIds)
    }
}
