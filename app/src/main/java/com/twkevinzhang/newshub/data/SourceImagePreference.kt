package com.twkevinzhang.newshub.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source

enum class ImageScope(internal val keyPrefix: String) {
    TIMELINE("source_image_timeline_"),
    DETAIL("source_image_detail_"),
}

/** A user's per-Source image choices; a null side follows the Source's declared default. */
data class SourceImageOverrides(
    val timeline: ImageQuality? = null,
    val detail: ImageQuality? = null,
) {
    fun forScope(scope: ImageScope): ImageQuality? = when (scope) {
        ImageScope.TIMELINE -> timeline
        ImageScope.DETAIL -> detail
    }
}

fun Source.defaultImageQuality(scope: ImageScope): ImageQuality = when (scope) {
    ImageScope.TIMELINE -> defaultTimelineImage
    ImageScope.DETAIL -> defaultDetailImage
}

fun Source.resolveImageQuality(scope: ImageScope, overrides: SourceImageOverrides?): ImageQuality =
    overrides?.forScope(scope) ?: defaultImageQuality(scope)

/** Ids of Sources whose cards currently render the original instead of the thumbnail. */
fun originalImageSourceIds(
    sources: List<Source>,
    overrides: Map<String, SourceImageOverrides>,
    scope: ImageScope,
): Set<String> = sources
    .filter { it.resolveImageQuality(scope, overrides[it.id]) == ImageQuality.ORIGINAL }
    .mapTo(mutableSetOf()) { it.id }

internal fun sourceImageKey(scope: ImageScope, sourceId: String) =
    stringPreferencesKey("${scope.keyPrefix}$sourceId")

internal fun parseSourceImageOverrides(preferences: Preferences): Map<String, SourceImageOverrides> {
    val timeline = mutableMapOf<String, ImageQuality>()
    val detail = mutableMapOf<String, ImageQuality>()
    preferences.asMap().forEach { (key, value) ->
        val quality = (value as? String)?.let { stored -> ImageQuality.entries.firstOrNull { it.name == stored } }
            ?: return@forEach
        when {
            key.name.startsWith(ImageScope.TIMELINE.keyPrefix) ->
                timeline[key.name.removePrefix(ImageScope.TIMELINE.keyPrefix)] = quality
            key.name.startsWith(ImageScope.DETAIL.keyPrefix) ->
                detail[key.name.removePrefix(ImageScope.DETAIL.keyPrefix)] = quality
        }
    }
    return (timeline.keys + detail.keys).associateWith { SourceImageOverrides(timeline[it], detail[it]) }
}
