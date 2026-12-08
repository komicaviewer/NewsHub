package com.twkevinzhang.newshub.ui.component

import coil.decode.ImageDecoderDecoder
import coil.memory.MemoryCache
import coil.request.ImageRequest

/**
 * Plays animated images (GIF, animated WebP/HEIF) for this request only. The image loader has no
 * animated decoder, so timeline thumbnails stay still; only images inside a thread opt in.
 *
 * The memory cache key ignores the decoder, so a still bitmap cached by a timeline card could
 * satisfy this request with a single frame. A separate key keeps the two apart.
 *
 * Frame-delay rewriting stays off: it wraps a GIF in an in-memory stream, so ImageDecoder can no
 * longer read the disk-cache file and copies the whole GIF into a Java byte array that lives as long
 * as the drawable. Threads with several 15 MB+ GIFs then exhaust the 256 MB Java heap.
 */
private val animatedDecoderFactory = ImageDecoderDecoder.Factory(enforceMinimumFrameDelay = false)

internal fun ImageRequest.Builder.animated(model: String, widthPx: Int? = null): ImageRequest.Builder =
    decoderFactory(animatedDecoderFactory)
        .memoryCacheKey(
            MemoryCache.Key(
                key = model,
                extras = buildMap {
                    put("animated", "true")
                    widthPx?.let { put("width", it.toString()) }
                },
            ),
        )
