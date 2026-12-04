package tw.kevinzhang.newshub.auth

import coil.key.Keyer
import coil.request.Options
import tw.kevinzhang.newshub.ui.component.ResourceModel

/** Gives [ResourceModel] a memory-cache key; without one Coil never caches it. */
class ResourceModelKeyer(
    private val cacheKeyProvider: ResourceCacheKeyProvider,
) : Keyer<ResourceModel> {
    override fun key(data: ResourceModel, options: Options): String? =
        cacheKeyProvider.resourceCacheKey(data.handle)
}
