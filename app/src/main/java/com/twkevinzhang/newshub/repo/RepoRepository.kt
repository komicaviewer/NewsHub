package com.twkevinzhang.newshub.repo

import kotlinx.coroutines.flow.Flow
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState

interface RepoRepository {
    fun getRepositoryDomains(): Flow<List<RepositoryDomain>>

    suspend fun addRepositoryDomain(domain: RepositoryDomain)
    /** Roll back an addition whose success has not been delivered to the user. */
    suspend fun discardUncommittedRepositoryDomain(domainId: String)
    suspend fun setRepositoryDomainState(domainId: String, state: RepositoryDomainState)
    /** Deletes the source and its credential. The same URL can be added again afterwards. */
    suspend fun removeRepositoryDomain(domainId: String)

    /** Adds a public HTTPS repository by URL; the official repository URL is a no-op. */
    suspend fun addRepoUrl(url: String)
    suspend fun removeRepoUrl(url: String)
}
