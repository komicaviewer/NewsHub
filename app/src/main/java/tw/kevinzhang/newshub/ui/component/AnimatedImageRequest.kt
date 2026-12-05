package tw.kevinzhang.newshub.ui.component

import coil.decode.ImageDecoderDecoder
import coil.memory.MemoryCache
import coil.request.ImageRequest

/**
 * Plays animated images (GIF, animated WebP/HEIF) for this request only. The image loader has no
 * animated decoder, so timeline thumbnails stay still; only images inside a thread opt in.
 *
 * The memory cache key ignores the decoder, so a still bitmap cached by a timeline card could
 * satisfy this request with a single frame. A separate key keeps the two apart.
 */
internal fun ImageRequest.Builder.animated(model: String, widthPx: Int? = null): ImageRequest.Builder =
    decoderFactory(ImageDecoderDecoder.Factory())
        .memoryCacheKey(
            MemoryCache.Key(
                key = model,
                extras = buildMap {
                    put("animated", "true")
                    widthPx?.let { put("width", it.toString()) }
                },
            ),
        )
