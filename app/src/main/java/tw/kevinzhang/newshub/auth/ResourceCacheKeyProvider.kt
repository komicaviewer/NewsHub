package tw.kevinzhang.newshub.auth

import tw.kevinzhang.extension_api.ResourceHandle

/**
 * Maps a live resource handle to a stable image-cache key derived from its source and URL.
 * Handle tokens are random per issue, so they cannot key a cache themselves. Revoked or
 * unknown handles map to null, which keeps cached bytes unreachable once access is revoked.
 */
interface ResourceCacheKeyProvider {
    fun resourceCacheKey(handle: ResourceHandle): String?
}
