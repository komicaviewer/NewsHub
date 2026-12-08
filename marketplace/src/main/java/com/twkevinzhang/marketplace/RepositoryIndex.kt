package com.twkevinzhang.marketplace

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import okhttp3.HttpUrl
import com.twkevinzhang.marketplace.data.AvailableSource
import com.twkevinzhang.marketplace.data.ExtensionInfo
import com.twkevinzhang.marketplace.data.InstallState
import com.twkevinzhang.marketplace.data.RemoteExtensionDto
import com.twkevinzhang.marketplace.data.RemoteSourceDto
import com.twkevinzhang.marketplace.data.RepoMetadata

internal const val REPO_METADATA_FILE = "repo.json"
internal const val EXTENSION_INDEX_FILE = "index.min.json"

private val gson = Gson()

internal fun RepositoryDomain.fileUrl(vararg segments: String): HttpUrl =
    baseUrl.newBuilder().apply { segments.forEach(::addPathSegment) }.build()

internal fun parseRepoMetadata(json: String): RepoMetadata =
    parse { gson.fromJson(json, RepoMetadata::class.java) }

/** Maps `index.min.json` to extensions whose APK and icon live under the repository's `apk/` and `icon/`. */
internal fun parseExtensionIndex(json: String, domain: RepositoryDomain): List<ExtensionInfo> {
    val type = object : TypeToken<List<RemoteExtensionDto>>() {}.type
    val entries: List<RemoteExtensionDto?> = parse { gson.fromJson(json, type) }
    return entries.filterNotNull().map { dto ->
        if (dto.pkg.isBlank() || dto.apkName.isBlank()) throw RepositoryException("Invalid extension index entry")
        ExtensionInfo(
            id = dto.pkg,
            name = dto.name,
            version = dto.versionCode,
            versionName = dto.versionName,
            language = dto.lang,
            // Private GitHub content needs credentials the image loader does not have.
            iconUrl = dto.iconName.takeIf { it.isNotBlank() && domain.access.kind == RepositoryAccessKind.PUBLIC_HTTPS }
                ?.let { domain.fileUrl("icon", it).toString() },
            apkUrl = domain.fileUrl("apk", dto.apkName).toString(),
            // Gson may leave a missing list null despite the Kotlin type.
            sources = (dto.sources as List<RemoteSourceDto?>?).orEmpty().filterNotNull()
                .map { AvailableSource(it.id, it.name, it.lang, it.baseUrl) },
            repositoryDomainId = domain.id,
        )
    }
}

/** Android's installer rejects signature-mismatched updates, so only the version is compared. */
internal fun installStateFor(installedVersionCode: Long?, indexVersionCode: Long): InstallState = when {
    installedVersionCode == null -> InstallState.NOT_INSTALLED
    installedVersionCode < indexVersionCode -> InstallState.UPDATE_AVAILABLE
    else -> InstallState.INSTALLED
}

private inline fun <T> parse(block: () -> T?): T = try {
    block() ?: throw RepositoryException("Repository file is empty")
} catch (error: JsonParseException) {
    throw RepositoryException("Invalid repository file", error)
}
