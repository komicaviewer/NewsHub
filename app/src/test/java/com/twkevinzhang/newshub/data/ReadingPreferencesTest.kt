package com.twkevinzhang.newshub.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingPreferencesTest {

    @Test
    fun `stored values map to their corresponding display modes`() {
        assertEquals(TimelineDisplayMode.MEDIA_FIRST, TimelineDisplayMode.fromStoredValue("MEDIA_FIRST"))
        assertEquals(ReplyDisplayMode.NESTED, ReplyDisplayMode.fromStoredValue("NESTED"))
        assertEquals(ReadTrackingMode.THREAD_OPENED, ReadTrackingMode.fromStoredValue("THREAD_OPENED"))
    }

    @Test
    fun `missing or invalid stored values use product defaults`() {
        assertEquals(TimelineDisplayMode.COMPACT, TimelineDisplayMode.fromStoredValue(null))
        assertEquals(TimelineDisplayMode.COMPACT, TimelineDisplayMode.fromStoredValue("grid"))
        assertEquals(ReplyDisplayMode.CONTEXTUAL, ReplyDisplayMode.fromStoredValue("tree"))
        assertEquals(ReadTrackingMode.POST_VISIBLE, ReadTrackingMode.fromStoredValue("on_open"))
    }

    @Test
    fun `novel theme cycles and invalid stored values fall back to defaults`() {
        assertEquals(NovelTheme.PAPER, NovelTheme.NIGHT.next())
        assertEquals(NovelTheme.NIGHT, NovelTheme.MOSS.next())
        assertEquals(NovelTheme.NIGHT, NovelTheme.fromStoredValue("sepia"))
        assertEquals(NOVEL_FONT_SIZE_DEFAULT, novelFontSizeFromStoredValue(null))
        assertEquals(NOVEL_FONT_SIZE_DEFAULT, novelFontSizeFromStoredValue(NOVEL_FONT_SIZE_MAX + 2))
        assertEquals(20, novelFontSizeFromStoredValue(20))
    }
}
