package com.twkevinzhang.newshub.ai

import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.RichTextLayout
import com.twkevinzhang.extension_api.model.plainText

/** The unit of translation: [range] is the paragraph indices that [text] replaces. */
data class TextBlock(val range: IntRange, val text: String, val isQuote: Boolean)

/**
 * Some sources emit one paragraph per line, so consecutive prose is joined into one block, as are
 * consecutive quotes. Anything else ends the block and is not translated.
 */
fun List<Paragraph>.textBlocks(): List<TextBlock> {
    val blocks = mutableListOf<TextBlock>()
    val lines = mutableListOf<String>()
    var start = 0
    var isQuote = false

    fun flush(end: Int) {
        val text = lines.joinToString("\n").trim()
        if (text.isNotEmpty()) blocks += TextBlock(start until end, text, isQuote)
        lines.clear()
    }

    forEachIndexed { index, paragraph ->
        val line = when (paragraph) {
            is Paragraph.Text -> paragraph.content
            is Paragraph.Quote -> paragraph.content
            is Paragraph.RichText -> paragraph.plainText().takeIf { paragraph.layout == RichTextLayout.PROSE }
            else -> null
        }
        val quote = paragraph is Paragraph.Quote
        if (lines.isNotEmpty() && (line == null || quote != isQuote)) flush(index)
        if (line != null) {
            if (lines.isEmpty()) {
                start = index
                isQuote = quote
            }
            lines += line
        }
    }
    flush(size)
    return blocks
}
