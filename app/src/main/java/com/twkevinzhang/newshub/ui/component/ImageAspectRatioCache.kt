package com.twkevinzhang.newshub.ui.component

import android.util.LruCache

/**
 * Remembers decoded aspect ratios so an image seen once keeps its height when it is composed
 * again (e.g. scrolling back), instead of collapsing to the placeholder ratio and jumping.
 * The ratio outlives Coil's caches, which lose an image once its resource handle is revoked.
 * The decoded pixel width is kept alongside so small images can be shown at their natural size
 * instead of being stretched to the column width.
 */
internal object ImageAspectRatioCache {
    private val ratios = LruCache<String, Float>(512)
    private val widthsPx = LruCache<String, Int>(512)

    fun get(key: String): Float? = ratios.get(key)

    fun widthPx(key: String): Int? = widthsPx.get(key)

    fun put(key: String, ratio: Float, widthPx: Int) {
        if (ratio.isFinite() && ratio > 0f) {
            ratios.put(key, ratio)
            widthsPx.put(key, widthPx)
        }
    }
}
