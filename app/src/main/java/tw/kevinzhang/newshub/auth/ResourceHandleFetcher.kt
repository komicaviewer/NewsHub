package tw.kevinzhang.newshub.auth

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.disk.DiskCache
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import okio.Buffer
import tw.kevinzhang.extension_api.HostResourceProvider
import tw.kevinzhang.extension_api.ResourceHandle
import tw.kevinzhang.newshub.ui.component.ResourceModel

/**
 * Coil fetcher that recognizes only Host-issued opaque resource handles.
 *
 * Coil only disk-caches inside its own HTTP fetcher, so this fetcher reads and writes the disk
 * cache itself. Lookups require a live handle: [ResourceCacheKeyProvider] returns no key for a
 * revoked one.
 */
class ResourceHandleFetcher private constructor(
    private val handle: ResourceHandle,
    private val options: Options,
    private val resourceProvider: HostResourceProvider,
    private val diskCache: DiskCache?,
    private val diskCacheKey: String?,
) : Fetcher {
    override suspend fun fetch(): SourceResult {
        readFromDiskCache()?.let { return it }
        val payload = resourceProvider.openResource(handle)
        writeToDiskCache(payload.bytes, payload.contentType)
        return SourceResult(
            source = ImageSource(Buffer().write(payload.bytes), options.context),
            mimeType = payload.contentType,
            dataSource = DataSource.NETWORK,
        )
    }

    private fun readFromDiskCache(): SourceResult? {
        val cache = diskCache ?: return null
        val key = diskCacheKey ?: return null
        if (!options.diskCachePolicy.readEnabled) return null
        val snapshot = cache.get(key) ?: return null
        val mimeType = runCatching {
            cache.fileSystem.read(snapshot.metadata) { readUtf8() }.ifBlank { null }
        }.getOrNull()
        return SourceResult(
            source = ImageSource(snapshot.data, cache.fileSystem, key, snapshot),
            mimeType = mimeType,
            dataSource = DataSource.DISK,
        )
    }

    private fun writeToDiskCache(bytes: ByteArray, contentType: String?) {
        val cache = diskCache ?: return
        val key = diskCacheKey ?: return
        if (!options.diskCachePolicy.writeEnabled) return
        val editor = cache.edit(key) ?: return
        try {
            cache.fileSystem.write(editor.data) { write(bytes) }
            cache.fileSystem.write(editor.metadata) { writeUtf8(contentType.orEmpty()) }
            editor.commit()
        } catch (e: Exception) {
            editor.abort()
        }
    }

    class Factory(
        private val resourceProvider: HostResourceProvider,
        private val cacheKeyProvider: ResourceCacheKeyProvider? = null,
    ) : Fetcher.Factory<ResourceModel> {
        override fun create(data: ResourceModel, options: Options, imageLoader: ImageLoader): Fetcher =
            ResourceHandleFetcher(
                handle = data.handle,
                options = options,
                resourceProvider = resourceProvider,
                diskCache = imageLoader.diskCache,
                diskCacheKey = cacheKeyProvider?.resourceCacheKey(data.handle),
            )
    }
}
