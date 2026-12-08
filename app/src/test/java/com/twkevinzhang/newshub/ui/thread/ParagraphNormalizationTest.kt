package com.twkevinzhang.newshub.ui.thread

import org.junit.Assert.assertEquals
import org.junit.Test
import com.twkevinzhang.extension_api.model.Paragraph

class ParagraphNormalizationTest {
    @Test
    fun runOfBreakMarkersBecomesOneEmptyLine() {
        val input = listOf(
            Paragraph.Text("a"),
            Paragraph.Text("\n"),
            Paragraph.Text(""),
            Paragraph.Text(" \n "),
            Paragraph.Text("b"),
        )

        assertEquals(
            listOf(Paragraph.Text("a"), Paragraph.Text(""), Paragraph.Text("b")),
            input.collapseBlankTextParagraphs(),
        )
    }

    @Test
    fun leadingAndTrailingBreakMarkersAreDropped() {
        val input = listOf(
            Paragraph.Text("\n"),
            Paragraph.Link("https://example.com"),
            Paragraph.Text(""),
        )

        assertEquals(listOf(Paragraph.Link("https://example.com")), input.collapseBlankTextParagraphs())
    }

    @Test
    fun singleBreakBetweenNonTextParagraphsIsKept() {
        val image = Paragraph.ImageInfo(raw = "https://example.com/a.png")
        val input = listOf(image, Paragraph.Text(""), Paragraph.Quote("q"))

        assertEquals(
            listOf(image, Paragraph.Text(""), Paragraph.Quote("q")),
            input.collapseBlankTextParagraphs(),
        )
    }
}
