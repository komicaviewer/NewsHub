package com.twkevinzhang.newshub.ui.thread

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post

class NovelReadingTest {
    private val longBody = "字".repeat(NOVEL_CHAPTER_MIN_CHARS) + "。"

    @Test
    fun opLongPostsBecomeChaptersAndOtherRepliesMoveToTheEnd() {
        val posts = listOf(
            post("1", "author", text("第一章 開端"), text(""), text(longBody)),
            post("2", "reader", text("好看")),
            post("3", "reader2", text("求更")),
            post("4", "author", text("今晚更新")),
            post("5", "author", text(longBody)),
            post("6", "reader", text("推")),
        )

        val reading = buildNovelReading(posts)

        assertEquals(listOf("1", "4", "5"), reading.sections.map { it.post.id })
        assertEquals(listOf(2, 0, 1), reading.sections.map { it.skippedReplies })
        assertTrue(reading.sections[1] is NovelSection.Note)
        assertEquals(listOf("第一章 開端", "第 2 篇"), reading.chapters.map { it.title })
        assertEquals(listOf("2", "3", "6"), reading.otherReplies.map { it.id })
    }

    @Test
    fun withoutAnyLongPostEveryOpPostIsAChapter() {
        val posts = listOf(
            post("1", "author", text("短篇內容，就這樣。")),
            post("2", "author", text("續篇內容，也很短。")),
        )

        val reading = buildNovelReading(posts)

        assertEquals(2, reading.chapters.size)
        assertEquals(listOf("第 1 篇", "第 2 篇"), reading.chapters.map { it.title })
    }

    @Test
    fun anonymousOpOnlyOwnsTheFirstPost() {
        val reading = buildNovelReading(listOf(post("1", null, text(longBody)), post("2", null, text("嗯"))))

        assertEquals(listOf("1"), reading.sections.map { it.post.id })
        assertEquals(listOf("2"), reading.otherReplies.map { it.id })
    }

    @Test
    fun adjacentTextRunsJoinAndBlankMarkersSplitParagraphs() {
        val image = Paragraph.ImageInfo(raw = "https://example.com/a.png")
        val blocks = novelBlocks(
            listOf(
                text("　　她說"),
                text("：「好。」"),
                text("\n"),
                text("第二段\n第三段"),
                image,
                Paragraph.Link("https://example.com"),
            ),
        )

        assertEquals(
            listOf(
                NovelBlock.Prose("她說：「好。」"),
                NovelBlock.Prose("第二段"),
                NovelBlock.Prose("第三段"),
                NovelBlock.Embedded(image, 0),
                NovelBlock.Embedded(Paragraph.Link("https://example.com"), null),
            ),
            blocks,
        )
    }

    @Test
    fun sentenceIsNotMistakenForAChapterTitle() {
        val reading = buildNovelReading(listOf(post("1", "a", text("她看著我，笑了。"), text(""), text(longBody))))

        assertEquals("第 1 篇", reading.chapters.single().title)
        assertEquals(2, reading.chapters.single().blocks.size)
    }

    @Test
    fun headingAfterAnOpeningIllustrationIsFoundAndShortLinksAreNot() {
        val image = Paragraph.ImageInfo(raw = "https://example.com/a.png")
        val reading = buildNovelReading(
            listOf(
                post("1", "a", image, text(""), text("#12 晚餐"), text(""), text(longBody)),
                post("2", "a", text("Pixiv"), text(""), text(longBody)),
            ),
        )

        assertEquals(listOf("#12 晚餐", "第 2 篇"), reading.chapters.map { it.title })
        assertEquals(listOf(NovelBlock.Embedded(image, 0), NovelBlock.Prose(longBody)), reading.chapters[0].blocks)
    }

    private fun text(content: String) = Paragraph.Text(content)

    private fun post(id: String, author: String?, vararg content: Paragraph) = Post(
        id = id,
        author = author,
        createdAt = null,
        thumbnail = null,
        content = content.toList(),
        comments = emptyList(),
    )
}
