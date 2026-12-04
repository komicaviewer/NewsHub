package tw.kevinzhang.newshub.ui.component

import android.content.Context
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size

/**
 * Builds the request used for inline post images. Prefetch and display share it so a prefetched
 * bitmap satisfies the on-screen request from the memory cache, and both record the image's
 * aspect ratio so its frame already has the final height when it scrolls into view.
 */
internal fun inlineImageRequest(
    context: Context,
    model: ResourceModel,
    widthPx: Int,
    aspectRatioKey: String,
): ImageRequest = ImageRequest.Builder(context)
    .data(model)
    // Decode to the full width regardless of the frame's current height; otherwise a tall image
    // would be decoded to fit the 16:9 placeholder and look blurry once the frame grows.
    .size(Size(Dimension(widthPx), Dimension.Undefined))
    .listener(onSuccess = { _, result ->
        val drawable = result.drawable
        if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            ImageAspectRatioCache.put(aspectRatioKey, drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight)
        }
    })
    .build()
