package com.twkevinzhang.newshub.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

enum class TranslationDisplay { REPLACE, BILINGUAL }

/** A user's per-Source AI choices. */
data class SourceAiPreference(
    val translateList: Boolean = false,
    val display: TranslationDisplay = TranslationDisplay.REPLACE,
)

private const val LIST_TRANSLATE_PREFIX = "source_ai_list_translate_"
private const val DISPLAY_PREFIX = "source_ai_translation_display_"

internal fun sourceListTranslateKey(sourceId: String) = booleanPreferencesKey("$LIST_TRANSLATE_PREFIX$sourceId")

internal fun sourceTranslationDisplayKey(sourceId: String) = stringPreferencesKey("$DISPLAY_PREFIX$sourceId")

internal fun parseSourceAiPreferences(preferences: Preferences): Map<String, SourceAiPreference> {
    val translateList = mutableSetOf<String>()
    val display = mutableMapOf<String, TranslationDisplay>()
    preferences.asMap().forEach { (key, value) ->
        when {
            key.name.startsWith(LIST_TRANSLATE_PREFIX) ->
                if (value == true) translateList += key.name.removePrefix(LIST_TRANSLATE_PREFIX)
            key.name.startsWith(DISPLAY_PREFIX) ->
                TranslationDisplay.entries.firstOrNull { it.name == value }
                    ?.let { display[key.name.removePrefix(DISPLAY_PREFIX)] = it }
        }
    }
    return (translateList + display.keys).associateWith {
        SourceAiPreference(it in translateList, display[it] ?: TranslationDisplay.REPLACE)
    }
}
