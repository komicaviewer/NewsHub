package com.twkevinzhang.newshub.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.RichTextColor
import com.twkevinzhang.extension_api.model.RichTextRun
import com.twkevinzhang.extension_api.model.ThreadSummary
import com.twkevinzhang.newshub.data.TranslationDisplay
import com.twkevinzhang.newshub.ui.collection.CardTranslation
import com.twkevinzhang.newshub.ui.theme.Futaba

class ThreadSummaryCardTest {
    @Test
    fun `reply count label abbreviates thousands`() {
        assertEquals("57", replyCountLabel(57))
        assertEquals("999", replyCountLabel(999))
        assertEquals("1k", replyCountLabel(1_234))
    }

    @Test
    fun `reply heat rises with count`() {
        assertEquals(Futaba.Faded, replyHeatColor(0))
        assertEquals(Futaba.Name, replyHeatColor(9))
        assertEquals(Futaba.Heat, replyHeatColor(10))
        assertEquals(Futaba.Subject, replyHeatColor(100))
    }

    @Test
    fun `card content keeps unique preview videos in order`() {
        val firstVideo = Paragraph.VideoInfo("https://example.com/first.mp4")
        val duplicateVideo = Paragraph.VideoInfo("https://example.com/first.mp4")
        val secondVideo = Paragraph.VideoInfo("https://example.com/second.mp4")
        val text = Paragraph.Text("content")

        val content = summary(
            previewContent = listOf(firstVideo, text, duplicateVideo, secondVideo),
        ).cardContent(alwaysUseRawImage = false)

        assertEquals(listOf(firstVideo, text, secondVideo), content.previewContent)
    }

    @Test
    fun `card content uses configured summary image when distinct from videos`() {
        val summary = summary(
            thumbnail = "https://example.com/thumb.jpg",
            rawImage = "https://example.com/raw.jpg",
            previewContent = listOf(Paragraph.VideoInfo("https://example.com/video.mp4")),
        )

        assertEquals(
            "https://example.com/thumb.jpg",
            summary.cardContent(alwaysUseRawImage = false).imageUrl,
        )
        assertEquals(
            "https://example.com/raw.jpg",
            summary.cardContent(alwaysUseRawImage = true).imageUrl,
        )
    }

    @Test
    fun `card content suppresses image when its URL is already rendered as video`() {
        val mediaUrl = "https://example.com/media.mp4"
        val summary = summary(
            thumbnail = mediaUrl,
            previewContent = listOf(Paragraph.VideoInfo(mediaUrl)),
        )

        assertNull(summary.cardContent(alwaysUseRawImage = false).imageUrl)
    }

    @Test
    fun `compact preview retains readable paragraph content`() {
        val content = summary(
            previewContent = listOf(
                Paragraph.Text("第一段"),
                Paragraph.RichText(
                    runs = listOf(
                        RichTextRun("保留", color = RichTextColor.GREEN),
                        RichTextRun("文字"),
                    ),
                ),
                Paragraph.Quote("引用內容"),
                Paragraph.Link("https://example.com"),
                Paragraph.VideoInfo("https://example.com/video.mp4"),
            ),
        ).cardContent(alwaysUseRawImage = false)

        assertEquals(
            "第一段\n保留文字\n> 引用內容\nhttps://example.com",
            content.compactPreviewText(),
        )
    }

    @Test
    fun `compact preview hides opaque host link handles`() {
        val content = summary(
            previewContent = listOf(
                Paragraph.Text("散りやがれ"),
                Paragraph.Link("newshub-link://e6652aea3f957af5/3/Dhs7QvjjOH5PPabcdefghijklmnopqrstuvwx"),
                Paragraph.Link("newshub-blocked://link"),
            ),
        ).cardContent(alwaysUseRawImage = false)

        assertEquals("散りやがれ", content.compactPreviewText())
    }

    @Test
    fun `source board label uses human readable source and board names`() {
        assertEquals(
            "Komica · 綜合",
            summary().sourceBoardLabel("Komica", "綜合"),
        )
        assertEquals(
            "https://example.com/board",
            summary().sourceBoardLabel(null, null),
        )
    }

    @Test
    fun `placeholder title promotes first preview line`() {
        val summary = summary(
            title = "無題",
            previewContent = listOf(
                Paragraph.Text("真正的第一行"),
                Paragraph.Text("後續摘要"),
            ),
        )

        val presentation = summary.cardPresentation(summary.cardContent(alwaysUseRawImage = false))

        assertEquals("真正的第一行", presentation.title)
        assertEquals("後續摘要", presentation.preview)
    }

    @Test
    fun `meaningful title keeps complete preview`() {
        val summary = summary(
            title = "討論標題",
            previewContent = listOf(Paragraph.Text("摘要內容")),
        )

        val presentation = summary.cardPresentation(summary.cardContent(alwaysUseRawImage = false))

        assertEquals("討論標題", presentation.title)
        assertEquals("摘要內容", presentation.preview)
    }

    @Test
    fun `replace translation swaps only translated texts`() {
        val presentation = ThreadSummaryCardPresentation(title = "原標題", preview = "原內文")

        val shown = presentation.translated(CardTranslation("譯標題", null, TranslationDisplay.REPLACE))

        assertEquals(ThreadSummaryCardPresentation(title = "譯標題", preview = "原內文"), shown)
    }

    @Test
    fun `bilingual translation keeps originals and adds translations`() {
        val presentation = ThreadSummaryCardPresentation(title = "原標題", preview = "原內文")

        val shown = presentation.translated(CardTranslation("譯標題", "譯內文", TranslationDisplay.BILINGUAL))

        assertEquals("原標題", shown.title)
        assertEquals("譯標題", shown.titleTranslation)
        assertEquals("原內文", shown.preview)
        assertEquals("譯內文", shown.previewTranslation)
        assertEquals(presentation, presentation.translated(null))
    }

    private fun summary(
        title: String? = null,
        thumbnail: String? = null,
        rawImage: String? = null,
        previewContent: List<Paragraph> = emptyList(),
    ) = ThreadSummary(
        sourceId = "source",
        boardUrl = "https://example.com/board",
        id = "thread",
        title = title,
        author = null,
        createdAt = null,
        commentCount = null,
        rawImage = rawImage,
        thumbnail = thumbnail,
        previewContent = previewContent,
    )
}
