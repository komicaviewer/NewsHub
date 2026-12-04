package tw.kevinzhang.newshub.ui.component

import android.util.LruCache

/**
 * Remembers decoded aspect ratios so an image seen once keeps its height when it is composed
 * again (e.g. scrolling back), instead of collapsing to the placeholder ratio and jumping.
 * The ratio outlives Coil's caches, which lose an image once its resource handle is revoked.
 */
internal object ImageAspectRatioCache {
    private val ratios = LruCache<String, Float>(512)

    fun get(key: String): Float? = ratios.get(key)

    fun put(key: String, ratio: Float) {
        if (ratio.isFinite() && ratio > 0f) ratios.put(key, ratio)
    }
}
