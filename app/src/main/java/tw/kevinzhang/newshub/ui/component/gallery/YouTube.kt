package tw.kevinzhang.newshub.ui.component.gallery

import java.net.URI
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import tw.kevinzhang.extension_api.model.Paragraph
import tw.kevinzhang.newshub.ui.component.appClickable
import tw.kevinzhang.newshub.ui.component.excludeFromSwipeBack

private val YouTubeVideoId = Regex("^[A-Za-z0-9_-]{11}$")
private val YouTubeHosts = setOf(
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
    "music.youtube.com",
    "youtube-nocookie.com",
    "www.youtube-nocookie.com",
)
private val YouTubePathPrefixes = listOf("embed", "shorts", "live", "v")

/** Video id of a YouTube watch/share/embed URL; null when [url] is not one. */
internal fun youTubeVideoIdOrNull(url: String?): String? {
    val uri = url?.trim()?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
    val host = uri.host?.lowercase() ?: return null
    val segments = uri.rawPath.orEmpty().split('/').filter(String::isNotEmpty)
    val candidate = when {
        host == "youtu.be" -> segments.firstOrNull()
        host !in YouTubeHosts -> null
        segments.firstOrNull() == "watch" -> uri.rawQuery.orEmpty().split('&')
            .firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
        segments.size >= 2 && segments[0] in YouTubePathPrefixes -> segments[1]
        else -> null
    }
    return candidate?.takeIf(YouTubeVideoId::matches)
}

/**
 * Only videos the extension marked as [Paragraph.VideoInfo.Site.YOUTUBE] are embedded; the host
 * does not reclassify unmarked URLs.
 */
internal val Paragraph.VideoInfo.youTubeVideoId: String?
    get() = if (site == Paragraph.VideoInfo.Site.YOUTUBE) youTubeVideoIdOrNull(url) else null

internal fun youTubeThumbnailUrl(videoId: String): String =
    "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

/** Shows the video's thumbnail until tapped, then swaps in the embedded player in place. */
@Composable
fun YouTubeEmbed(videoId: String, modifier: Modifier = Modifier) {
    var playing by rememberSaveable(videoId) { mutableStateOf(false) }
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (playing) {
            YouTubeInlinePlayer(videoId = videoId, modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model = youTubeThumbnailUrl(videoId),
                contentDescription = "播放 YouTube 影片",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .appClickable { playing = true },
            )
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(56.dp)
                    .background(Color(0xFFE62117), CircleShape),
            )
        }
    }
}

@Composable
private fun YouTubeInlinePlayer(videoId: String, modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    AndroidView(
        factory = { context ->
            YouTubePlayerView(context).apply {
                enableAutomaticInitialization = false
                lifecycle.addObserver(this)
                initialize(
                    object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            youTubePlayer.loadVideo(videoId, 0f)
                        }
                    },
                    IFramePlayerOptions.Builder(context).controls(1).fullscreen(0).rel(0).build(),
                )
            }
        },
        onRelease = { view ->
            lifecycle.removeObserver(view)
            view.release()
        },
        modifier = modifier.excludeFromSwipeBack(),
    )
}
