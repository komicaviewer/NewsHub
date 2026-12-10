package com.twkevinzhang.newshub.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardPage
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.ThreadSummary

class SourceImagePreferenceTest {
    private val thumbFirst = source("a", timeline = ImageQuality.THUMBNAIL, detail = ImageQuality.ORIGINAL)

    @Test
    fun `without an override the Source default applies per scope`() {
        assertEquals(ImageQuality.THUMBNAIL, thumbFirst.resolveImageQuality(ImageScope.TIMELINE, null))
        assertEquals(ImageQuality.ORIGINAL, thumbFirst.resolveImageQuality(ImageScope.DETAIL, null))
    }

    @Test
    fun `an override wins only for its own scope`() {
        val overrides = SourceImageOverrides(timeline = ImageQuality.ORIGINAL)

        assertEquals(ImageQuality.ORIGINAL, thumbFirst.resolveImageQuality(ImageScope.TIMELINE, overrides))
        assertEquals(ImageQuality.ORIGINAL, thumbFirst.resolveImageQuality(ImageScope.DETAIL, overrides))
        assertEquals(
            ImageQuality.THUMBNAIL,
            thumbFirst.resolveImageQuality(ImageScope.DETAIL, SourceImageOverrides(detail = ImageQuality.THUMBNAIL)),
        )
    }

    @Test
    fun `original source ids combine defaults and overrides`() {
        val rawDefault = source("b", timeline = ImageQuality.ORIGINAL, detail = ImageQuality.ORIGINAL)
        val ids = originalImageSourceIds(
            sources = listOf(thumbFirst, rawDefault),
            overrides = mapOf(
                "a" to SourceImageOverrides(timeline = ImageQuality.ORIGINAL),
                "b" to SourceImageOverrides(timeline = ImageQuality.THUMBNAIL),
            ),
            scope = ImageScope.TIMELINE,
        )

        assertEquals(setOf("a"), ids)
    }

    @Test
    fun `stored keys parse into per Source overrides and skip unknown values`() {
        val prefs = mutablePreferencesOf(
            sourceImageKey(ImageScope.TIMELINE, "a") to "ORIGINAL",
            sourceImageKey(ImageScope.DETAIL, "a") to "THUMBNAIL",
            sourceImageKey(ImageScope.DETAIL, "b") to "ORIGINAL",
            sourceImageKey(ImageScope.TIMELINE, "c") to "bogus",
        )

        val parsed = parseSourceImageOverrides(prefs)

        assertEquals(SourceImageOverrides(ImageQuality.ORIGINAL, ImageQuality.THUMBNAIL), parsed["a"])
        assertEquals(SourceImageOverrides(null, ImageQuality.ORIGINAL), parsed["b"])
        assertNull(parsed["c"])
    }

    @Test
    fun `gallery upscale is off unless the Source turned it on`() {
        val prefs = mutablePreferencesOf(
            galleryUpscaleKey("a") to true,
            galleryUpscaleKey("b") to false,
            sourceImageKey(ImageScope.DETAIL, "c") to "ORIGINAL",
        )

        val parsed = parseSourceImageOverrides(prefs)

        assertEquals(SourceImageOverrides(upscaleSmallGalleryImages = true), parsed["a"])
        assertEquals(false, parsed["b"]?.upscaleSmallGalleryImages ?: false)
        assertEquals(SourceImageOverrides(detail = ImageQuality.ORIGINAL), parsed["c"])
        assertEquals(false, SourceImageOverrides().upscaleSmallGalleryImages)
    }

    @Test
    fun `gallery upscale combines with image quality choices of the same Source`() {
        val prefs = mutablePreferencesOf(
            sourceImageKey(ImageScope.TIMELINE, "a") to "ORIGINAL",
            galleryUpscaleKey("a") to true,
        )

        assertEquals(
            SourceImageOverrides(timeline = ImageQuality.ORIGINAL, upscaleSmallGalleryImages = true),
            parseSourceImageOverrides(prefs)["a"],
        )
    }

    private fun source(id: String, timeline: ImageQuality, detail: ImageQuality) = object : Source {
        override val id = id
        override val name = id
        override val language = "zh-TW"
        override val version = 1
        override val iconUrl: String? = null
        override val defaultTimelineImage = timeline
        override val defaultDetailImage = detail
        override val needsLogin = false
        override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())
        override suspend fun getThreadSummaries(board: Board, page: Int) = emptyList<ThreadSummary>()
        override suspend fun getThread(summary: ThreadSummary) = error("not used")
    }
}
