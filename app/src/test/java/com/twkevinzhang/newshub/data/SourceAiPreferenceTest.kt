package com.twkevinzhang.newshub.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceAiPreferenceTest {
    @Test
    fun `list translation is off and translations replace the original by default`() {
        assertEquals(SourceAiPreference(false, TranslationDisplay.REPLACE), SourceAiPreference())
        assertEquals(emptyMap<String, SourceAiPreference>(), parseSourceAiPreferences(mutablePreferencesOf()))
    }

    @Test
    fun `both keys of one Source combine and stay separate from other Sources`() {
        val prefs = mutablePreferencesOf(
            sourceListTranslateKey("a") to true,
            sourceTranslationDisplayKey("a") to "BILINGUAL",
            sourceListTranslateKey("b") to true,
            sourceTranslationDisplayKey("c") to "BILINGUAL",
            galleryUpscaleKey("d") to true,
        )

        val parsed = parseSourceAiPreferences(prefs)

        assertEquals(SourceAiPreference(true, TranslationDisplay.BILINGUAL), parsed["a"])
        assertEquals(SourceAiPreference(translateList = true), parsed["b"])
        assertEquals(SourceAiPreference(display = TranslationDisplay.BILINGUAL), parsed["c"])
        assertNull(parsed["d"])
    }

    @Test
    fun `unknown display values are ignored`() {
        val prefs = mutablePreferencesOf(
            sourceTranslationDisplayKey("a") to "bogus",
            sourceListTranslateKey("b") to true,
            sourceTranslationDisplayKey("b") to "bogus",
        )

        val parsed = parseSourceAiPreferences(prefs)

        assertNull(parsed["a"])
        assertEquals(SourceAiPreference(translateList = true), parsed["b"])
    }
}
