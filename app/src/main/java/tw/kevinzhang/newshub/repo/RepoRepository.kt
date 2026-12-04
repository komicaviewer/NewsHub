package tw.kevinzhang.newshub.repo

import kotlinx.coroutines.flow.Flow
import tw.kevinzhang.marketplace.RepositoryDomain
import tw.kevinzhang.marketplace.RepositoryDomainState

interface RepoRepository {
    fun getRepositoryDomains(): Flow<List<RepositoryDomain>>

    suspend fun addRepositoryDomain(domain: RepositoryDomain)
    /** Roll back an addition whose success has not been delivered to the user. */
    suspend fun discardUncommittedRepositoryDomain(domainId: String)
    suspend fun setRepositoryDomainState(domainId: String, state: RepositoryDomainState)

    /** Adds a public HTTPS repository by URL; the official repository URL is a no-op. */
    suspend fun addRepoUrl(url: String)
    suspend fun removeRepoUrl(url: String)
}
