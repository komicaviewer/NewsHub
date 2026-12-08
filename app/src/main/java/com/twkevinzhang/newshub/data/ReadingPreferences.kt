package com.twkevinzhang.newshub.data

/** Controls how thread cards are presented in collection timelines. */
enum class TimelineDisplayMode {
    COMPACT,
    MEDIA_FIRST;

    companion object {
        fun fromStoredValue(value: String?): TimelineDisplayMode =
            entries.firstOrNull { it.name == value } ?: COMPACT
    }
}

/** Controls whether replies are shown chronologically or grouped by their reply relationship. */
enum class ReplyDisplayMode {
    CONTEXTUAL,
    NESTED;

    companion object {
        fun fromStoredValue(value: String?): ReplyDisplayMode =
            entries.firstOrNull { it.name == value } ?: CONTEXTUAL
    }
}

/** Controls when a thread or post is added to the reading history. */
enum class ReadTrackingMode {
    POST_VISIBLE,
    THREAD_OPENED;

    companion object {
        fun fromStoredValue(value: String?): ReadTrackingMode =
            entries.firstOrNull { it.name == value } ?: POST_VISIBLE
    }
}

/** Page colours of the novel reader. */
enum class NovelTheme {
    NIGHT,
    PAPER,
    MOSS;

    fun next(): NovelTheme = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStoredValue(value: String?): NovelTheme =
            entries.firstOrNull { it.name == value } ?: NIGHT
    }
}

const val NOVEL_FONT_SIZE_MIN = 14
const val NOVEL_FONT_SIZE_MAX = 26
const val NOVEL_FONT_SIZE_DEFAULT = 18

fun novelFontSizeFromStoredValue(value: Int?): Int =
    value?.takeIf { it in NOVEL_FONT_SIZE_MIN..NOVEL_FONT_SIZE_MAX } ?: NOVEL_FONT_SIZE_DEFAULT

data class ReadingPreferences(
    val timelineDisplayMode: TimelineDisplayMode = TimelineDisplayMode.COMPACT,
    val replyDisplayMode: ReplyDisplayMode = ReplyDisplayMode.CONTEXTUAL,
    val readTrackingMode: ReadTrackingMode = ReadTrackingMode.POST_VISIBLE,
    val novelTheme: NovelTheme = NovelTheme.NIGHT,
    val novelFontSize: Int = NOVEL_FONT_SIZE_DEFAULT,
)
