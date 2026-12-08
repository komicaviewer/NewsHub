package com.twkevinzhang.marketplace.data

import com.twkevinzhang.marketplace.RepositoryDomains

/** `repo.json` at the repository base. */
data class RepoMetadata(
    val name: String = "",
    val description: String = "",
    val iconUrl: String? = null,
    val website: String? = null,
)

data class ExtensionInfo(
    val id: String,
    val name: String,
    val version: Long,
    val versionName: String,
    val language: String,
    val iconUrl: String?,
    val apkUrl: String,
    /** Sources bundled in this extension. */
    val sources: List<AvailableSource> = emptyList(),
    val repositoryDomainId: String = RepositoryDomains.OFFICIAL_ID,
)

/** Metadata for a single Source inside an extension, as declared in index.min.json. */
data class AvailableSource(
    val id: String,
    val name: String,
    val lang: String,
    val baseUrl: String,
)

enum class InstallState { NOT_INSTALLED, INSTALLED, UPDATE_AVAILABLE }

/** Fine-grained install progress, used for reactive UI updates. */
enum class InstallStep {
    IDLE,
    PENDING,
    DOWNLOADING,
    INSTALLING,
    INSTALLED,
    ERROR,
}

/** One entry of the flat `index.min.json` array. */
internal data class RemoteExtensionDto(
    val pkg: String = "",
    val name: String = "",
    val versionCode: Long = 1,
    val versionName: String = "1.0",
    val lang: String = "",
    val apkName: String = "",
    val iconName: String = "",
    val sources: List<RemoteSourceDto> = emptyList(),
)

internal data class RemoteSourceDto(
    val id: String = "",
    val name: String = "",
    val lang: String = "",
    val baseUrl: String = "",
)
