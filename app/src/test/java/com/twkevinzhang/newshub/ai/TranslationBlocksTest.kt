package com.twkevinzhang.newshub.ai

import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.RichTextLayout
import com.twkevinzhang.extension_api.model.RichTextRun
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationBlocksTest {
    private fun rich(vararg parts: String, layout: RichTextLayout = RichTextLayout.PROSE) =
        Paragraph.RichText(parts.map { RichTextRun(it) }, layout)

    @Test
    fun textBlocks_mergesLines() {
        val blocks = listOf(
            Paragraph.Text("a"),
            Paragraph.Text("b"),
            Paragraph.Quote("q"),
            Paragraph.Text("c"),
            Paragraph.ImageInfo(raw = "https://x/i.png"),
            Paragraph.Text("d"),
        ).textBlocks()

        assertEquals(
            listOf(
                TextBlock(0..1, "a\nb", false),
                TextBlock(2..2, "q", true),
                TextBlock(3..3, "c", false),
                TextBlock(5..5, "d", false),
            ),
            blocks,
        )
    }

    @Test
    fun textBlocks_mergesProseRichTextAndQuotes() {
        val blocks = listOf(
            Paragraph.Text(""),
            rich("a", "b"),
            Paragraph.Text(""),
            Paragraph.Text("c"),
            Paragraph.Quote("q1"),
            Paragraph.Quote("q2"),
        ).textBlocks()

        assertEquals(
            listOf(TextBlock(0..3, "ab\n\nc", false), TextBlock(4..5, "q1\nq2", true)),
            blocks,
        )
    }

    @Test
    fun textBlocks_skipsPreformattedAndBlank() {
        val blocks = listOf(
            Paragraph.Text("a"),
            rich("AA", layout = RichTextLayout.PREFORMATTED_WRAP),
            Paragraph.Text("  "),
            Paragraph.Link("https://x"),
            Paragraph.Quote("\n"),
            Paragraph.VideoInfo("https://x/v"),
            Paragraph.Text("b"),
            Paragraph.ReplyTo("1", "preview"),
        ).textBlocks()

        assertEquals(listOf(TextBlock(0..0, "a", false), TextBlock(6..6, "b", false)), blocks)
    }
}
