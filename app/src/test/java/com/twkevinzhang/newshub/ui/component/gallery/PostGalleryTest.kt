package com.twkevinzhang.newshub.ui.component.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.layout.ContentScale
import org.junit.Test
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.RichTextRun

class PostGalleryTest {

    @Test
    fun galleryMediaItems_preservesMixedImageAndVideoOrder() {
        val imageOne = Paragraph.ImageInfo(raw = "https://example.com/1.jpg")
        val video = Paragraph.VideoInfo(url = "https://example.com/video.mp4")
        val imageTwo = Paragraph.ImageInfo(raw = "https://example.com/2.jpg")

        val result = galleryMediaItems(
            listOf(
                Paragraph.Text("before"),
                imageOne,
                Paragraph.Quote("between"),
                video,
                imageTwo,
            ),
        )

        assertEquals(listOf(imageOne, video, imageTwo), result)
    }

    @Test
    fun galleryMediaItems_returnsEmptyListForTextOnlyPost() {
        val result = galleryMediaItems(
            listOf(
                Paragraph.Text("text"),
                Paragraph.ReplyTo(targetId = "123"),
                Paragraph.Link("https://example.com"),
            ),
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun galleryInitialPage_clampsToAvailableMedia() {
        assertEquals(0, galleryInitialPage(startIndex = -2, itemCount = 3))
        assertEquals(1, galleryInitialPage(startIndex = 1, itemCount = 3))
        assertEquals(2, galleryInitialPage(startIndex = 8, itemCount = 3))
        assertEquals(0, galleryInitialPage(startIndex = 2, itemCount = 0))
    }

    @Test
    fun galleryCaption_joinsTextParagraphsAndSkipsMedia() {
        val result = galleryCaption(
            listOf(
                Paragraph.ReplyTo(targetId = "123"),
                Paragraph.Text("  first line  "),
                Paragraph.ImageInfo(raw = "https://example.com/1.jpg"),
                Paragraph.Quote("quoted"),
                Paragraph.RichText(listOf(RichTextRun("rich "), RichTextRun("text"))),
                Paragraph.Text("   "),
                Paragraph.Link("https://example.com"),
            ),
        )

        assertEquals(
            ">>123\nfirst line\n> quoted\nrich text\nhttps://example.com",
            result,
        )
    }

    @Test
    fun galleryCaption_isEmptyWhenPostHasOnlyMedia() {
        val result = galleryCaption(
            listOf(
                Paragraph.ImageInfo(raw = "https://example.com/1.jpg"),
                Paragraph.VideoInfo(url = "https://example.com/video.mp4"),
            ),
        )

        assertEquals("", result)
    }

    @Test
    fun galleryChrome_imagePageFollowsTapToggle() {
        assertEquals(GalleryChrome(showTopBar = true, showBottomPanel = true), galleryChrome(true, isVideoPage = false))
        assertEquals(GalleryChrome(showTopBar = false, showBottomPanel = false), galleryChrome(false, isVideoPage = false))
    }

    @Test
    fun galleryChrome_videoPageKeepsTopBarAndLeavesPlayerControlsUncovered() {
        assertEquals(GalleryChrome(showTopBar = true, showBottomPanel = false), galleryChrome(true, isVideoPage = true))
        assertEquals(GalleryChrome(showTopBar = true, showBottomPanel = false), galleryChrome(false, isVideoPage = true))
    }

    @Test
    fun galleryContentScale_keepsSmallImagesUnlessSourceOptsIntoUpscale() {
        assertEquals(ContentScale.Inside, galleryContentScale(upscaleSmallImages = false))
        assertEquals(ContentScale.Fit, galleryContentScale(upscaleSmallImages = true))
    }
}
