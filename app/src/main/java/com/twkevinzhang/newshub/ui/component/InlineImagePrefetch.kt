package com.twkevinzhang.newshub.ui.component

import android.content.Context
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post

private const val PREFETCH_POSTS_AROUND_VIEWPORT = 3

/**
 * Builds the request used for inline post images. Prefetch and display share it so a prefetched
 * bitmap satisfies the on-screen request from the memory cache, and both record the image's
 * aspect ratio so its frame already has the final height when it scrolls into view.
 */
internal fun inlineImageRequest(
    context: Context,
    model: String,
    widthPx: Int,
    aspectRatioKey: String,
): ImageRequest = ImageRequest.Builder(context)
    .data(model)
    .animated(model, widthPx)
    // Decode to the full width regardless of the frame's current height; otherwise a tall image
    // would be decoded to fit the 16:9 placeholder and look blurry once the frame grows.
    .size(Size(Dimension(widthPx), Dimension.Undefined))
    .listener(onSuccess = { _, result ->
        val drawable = result.drawable
        if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            ImageAspectRatioCache.put(
                aspectRatioKey,
                drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight,
                drawable.intrinsicWidth,
            )
        }
    })
    .build()

/** Loads inline images of the posts just outside the viewport before they scroll into view. */
@Composable
fun PrefetchPostImages(
    listState: LazyListState,
    posts: List<Post>,
    alwaysUseRawImage: Boolean,
) {
    val context = LocalContext.current
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    LaunchedEffect(listState, posts, alwaysUseRawImage, widthPx) {
        val indexById = posts.withIndex().associate { (index, post) -> post.id to index }
        val requested = mutableSetOf<String>()
        val pending = mutableListOf<Disposable>()
        try {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { indexById[it.key] } }
                .map { visible -> if (visible.isEmpty()) null else visible.min()..visible.max() }
                .distinctUntilChanged()
                .collect { visible ->
                    if (visible == null) return@collect
                    val from = (visible.first - PREFETCH_POSTS_AROUND_VIEWPORT).coerceAtLeast(0)
                    val to = (visible.last + PREFETCH_POSTS_AROUND_VIEWPORT).coerceAtMost(posts.lastIndex)
                    for (index in from..to) {
                        posts[index].content.filterIsInstance<Paragraph.ImageInfo>().forEach { image ->
                            val url = selectImageUrl(image.raw, image.thumb, alwaysUseRawImage)
                            if (!requested.add(url) || ImageAspectRatioCache.get(url) != null) return@forEach
                            val model = mediaUrlOrNull(url) ?: return@forEach
                            pending += context.imageLoader.enqueue(inlineImageRequest(context, model, widthPx, url))
                        }
                    }
                    pending.removeAll { it.isDisposed }
                }
        } finally {
            pending.forEach(Disposable::dispose)
        }
    }
}
