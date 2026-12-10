package com.twkevinzhang.newshub.ui.thread

import com.twkevinzhang.extension_api.model.Comment
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.newshub.data.TranslationDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

class PostTranslationTest {
    private val paragraphs = listOf(
        Paragraph.Text("a"),
        Paragraph.Text("b"),
        Paragraph.ImageInfo(raw = "https://x/i.png"),
        Paragraph.Quote("q"),
        Paragraph.Text("untranslated"),
    )
    private val byText = mapOf("a\nb" to "譯ab", "q" to "譯q")

    @Test
    fun replace_swapsTranslatedBlocks() {
        assertEquals(
            listOf(
                ParagraphSlot.Translated("譯ab", isQuote = false, tappable = true),
                ParagraphSlot.Original(2, tappable = false),
                ParagraphSlot.Translated("譯q", isQuote = true, tappable = true),
                ParagraphSlot.Original(4, tappable = false),
            ),
            paragraphSlots(paragraphs, PostTranslation(byText, TranslationDisplay.REPLACE), showOriginal = false),
        )
    }

    @Test
    fun replace_showingOriginal_tapsBack() {
        assertEquals(
            listOf(
                ParagraphSlot.Original(0, tappable = true),
                ParagraphSlot.Original(1, tappable = true),
                ParagraphSlot.Original(2, tappable = false),
                ParagraphSlot.Original(3, tappable = true),
                ParagraphSlot.Original(4, tappable = false),
            ),
            paragraphSlots(paragraphs, PostTranslation(byText, TranslationDisplay.REPLACE), showOriginal = true),
        )
    }

    @Test
    fun bilingual_appendsAfterBlock() {
        assertEquals(
            listOf(
                ParagraphSlot.Original(0, tappable = false),
                ParagraphSlot.Original(1, tappable = false),
                ParagraphSlot.Translated("譯ab", isQuote = false, tappable = false),
                ParagraphSlot.Original(2, tappable = false),
                ParagraphSlot.Original(3, tappable = false),
                ParagraphSlot.Translated("譯q", isQuote = true, tappable = false),
                ParagraphSlot.Original(4, tappable = false),
            ),
            paragraphSlots(paragraphs, PostTranslation(byText, TranslationDisplay.BILINGUAL), showOriginal = false),
        )
    }

    @Test
    fun noTranslation_allOriginal() {
        assertEquals(
            paragraphs.indices.map { ParagraphSlot.Original(it, tappable = false) },
            paragraphSlots(paragraphs, null, showOriginal = false),
        )
    }

    private fun post(id: String, text: String, comments: List<Comment> = emptyList()) = Post(
        id = id,
        author = null,
        createdAt = null,
        thumbnail = null,
        content = listOf(Paragraph.Text(text)),
        comments = comments,
    )

    @Test
    fun translationWindow_visiblePlusAhead() {
        val comment = Comment(id = "c", author = null, createdAt = null, content = listOf(Paragraph.Text("comment")))
        val posts = listOf(post("1", "p1", listOf(comment))) + (2..20).map { post("$it", "p$it") }
        val entries = buildThreadListEntries(
            posts.map { ThreadedPost(it, actualDepth = 0, visualDepth = 0, parentId = null) },
            posts.associate { it.id to CommentUiState(it.comments) },
        )

        val window = translationWindow(entries, visibleKeys = setOf("3", "4"), ahead = 2)

        assertEquals(listOf("p3", "p4", "p5", "p6"), window.map { (it.first() as Paragraph.Text).content })

        val withComment = translationWindow(entries, visibleKeys = setOf("1"), ahead = 1)
        assertEquals(listOf("p1", "comment"), withComment.map { (it.first() as Paragraph.Text).content })
    }

    @Test
    fun visibleWindow_clampsToEnd() {
        val items = (1..5).map { "$it" }
        assertEquals(listOf("4", "5"), visibleWindow(items, { it }, setOf("4"), ahead = 10))
        assertEquals(emptyList<String>(), visibleWindow(items, { it }, setOf("x")))
    }
}
