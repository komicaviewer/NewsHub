package com.twkevinzhang.newshub.ui.thread

import com.twkevinzhang.extension_api.model.Paragraph

/**
 * Extensions emit a blank [Paragraph.Text] ("" or "\n") as a line-break marker. Each paragraph is
 * already laid out on its own line, so a run of markers would stack into a tall gap; a "\n" marker
 * alone renders two empty lines. Keeps at most one single-line marker between other paragraphs.
 */
internal fun List<Paragraph>.collapseBlankTextParagraphs(): List<Paragraph> {
    val result = ArrayList<Paragraph>(size)
    var pendingBreak = false
    for (paragraph in this) {
        if (paragraph.isBlankText()) {
            pendingBreak = result.isNotEmpty()
            continue
        }
        if (pendingBreak) result += BlankLine
        pendingBreak = false
        result += paragraph
    }
    return result
}

internal fun Paragraph.isBlankText(): Boolean = this is Paragraph.Text && content.isBlank()

private val BlankLine = Paragraph.Text("")
