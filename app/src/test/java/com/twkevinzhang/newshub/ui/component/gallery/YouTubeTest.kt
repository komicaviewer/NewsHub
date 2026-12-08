package com.twkevinzhang.newshub.ui.component.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.twkevinzhang.extension_api.model.Paragraph

class YouTubeTest {
    private val id = "dQw4w9WgXcQ"

    @Test
    fun `recognises every common YouTube url form`() {
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?feature=share&v=$id&t=30",
            "http://youtube.com/watch?v=$id",
            "https://youtu.be/$id?si=abc",
            "https://www.youtube.com/embed/$id?autoplay=1",
            "https://www.youtube-nocookie.com/embed/$id",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/live/$id",
            "  https://music.youtube.com/watch?v=$id  ",
        ).forEach { assertEquals(it, id, youTubeVideoIdOrNull(it)) }
    }

    @Test
    fun `rejects non YouTube or malformed urls`() {
        listOf(
            null,
            "",
            "https://example.com/watch?v=$id",
            "https://www.youtube.com.evil.com/watch?v=$id",
            "javascript:alert(1)//youtu.be/$id",
            "https://www.youtube.com/channel/UC123",
            "https://www.youtube.com/watch?v=short",
            "https://youtu.be/",
            "https://i.imgur.com/abc.mp4",
        ).forEach { assertNull(it, youTubeVideoIdOrNull(it)) }
    }

    @Test
    fun `embeds only videos the extension marked as YouTube`() {
        val url = "https://www.youtube.com/watch?v=$id"
        assertEquals(id, Paragraph.VideoInfo(url, Paragraph.VideoInfo.Site.YOUTUBE).youTubeVideoId)
        assertNull(Paragraph.VideoInfo(url).youTubeVideoId)
    }
}
