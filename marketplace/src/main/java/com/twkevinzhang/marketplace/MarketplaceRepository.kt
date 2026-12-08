package com.twkevinzhang.marketplace

import com.twkevinzhang.marketplace.data.ExtensionInfo
import com.twkevinzhang.marketplace.data.InstallState
import com.twkevinzhang.marketplace.data.RepoMetadata
import java.io.File

interface MarketplaceRepository {
    /**
     * Reads `repo.json` and `index.min.json` through [credential] (or no credential for public HTTPS)
     * to prove [domain] is a readable repository. Nothing is persisted.
     */
    suspend fun validateRepository(domain: RepositoryDomain, credential: RepositoryAccessCredential?)

    suspend fun fetchRepoMetadata(domain: RepositoryDomain): RepoMetadata
    suspend fun fetchExtensions(domain: RepositoryDomain): List<ExtensionInfo>

    fun getInstallState(info: ExtensionInfo): InstallState

    /** Downloads the APK of [info] from [domain] into a cache file. */
    suspend fun downloadApk(domain: RepositoryDomain, info: ExtensionInfo): File

    /** Keep a repository session lease through download and installer dispatch. */
    suspend fun withRepositoryAccess(domain: RepositoryDomain, action: suspend () -> Unit) { action() }
}
