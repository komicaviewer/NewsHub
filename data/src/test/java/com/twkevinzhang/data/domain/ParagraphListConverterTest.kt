package com.twkevinzhang.data.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.RichTextColor
import com.twkevinzhang.extension_api.model.RichTextEmphasis
import com.twkevinzhang.extension_api.model.RichTextLayout
import com.twkevinzhang.extension_api.model.RichTextRun

class ParagraphListConverterTest {
    @Test
    fun `round trips rich text formatting metadata`() {
        val paragraphs = listOf(
            Paragraph.RichText(
                runs = listOf(
                    RichTextRun(
                        text = "綠字",
                        color = RichTextColor.GREEN,
                        emphasis = RichTextEmphasis.BRIGHT,
                        linkUrl = "https://example.com",
                    ),
                    RichTextRun("\n保留空白"),
                ),
                layout = RichTextLayout.PREFORMATTED_WRAP,
            ),
        )

        assertEquals(paragraphs, ParagraphListConverter().fromJson(ParagraphListConverter().toJson(paragraphs)))
    }
}
