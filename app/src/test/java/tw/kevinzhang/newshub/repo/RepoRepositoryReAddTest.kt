package tw.kevinzhang.newshub.repo

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tw.kevinzhang.marketplace.RepositoryAccessCredential
import tw.kevinzhang.marketplace.RepositoryCredentialStore
import tw.kevinzhang.marketplace.RepositoryDomain
import tw.kevinzhang.marketplace.RepositoryDomainState

class RepoRepositoryReAddTest {
    @get:Rule val folder = TemporaryFolder()

    private class NoCredentials : RepositoryCredentialStore {
        override suspend fun getCredential(domainId: String): RepositoryAccessCredential? = null
        override suspend fun saveCredential(domainId: String, credential: RepositoryAccessCredential) = Unit
        override suspend fun deleteCredential(domainId: String) = Unit
    }

    private fun repository() = RepoRepositoryImpl(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.Unconfined)) { folder.newFile("repo.preferences_pb") },
        CoroutineScope(Dispatchers.Unconfined),
        NoCredentials(),
    )

    @Test fun `a revoked source can be added again with the same url`() = runBlocking {
        val repository = repository()
        val url = "https://github.com/komicaviewer/private-extensions"
        val first = RepositoryDomain.create(url)
        repository.addRepositoryDomain(first)
        repository.setRepositoryDomainState(first.id, RepositoryDomainState.REVOKED)

        val second = RepositoryDomain.create(url)
        repository.addRepositoryDomain(second)

        val matching = repository.getRepositoryDomains().first().filter { it.canonicalBaseUrl == second.canonicalBaseUrl }
        assertEquals(listOf(second.id), matching.map { it.id })
        assertEquals(RepositoryDomainState.ACTIVE, matching.single().state)
    }

    @Test fun `an active source still rejects the same url`() {
        val repository = repository()
        val url = "https://github.com/komicaviewer/private-extensions"
        runBlocking { repository.addRepositoryDomain(RepositoryDomain.create(url)) }

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.addRepositoryDomain(RepositoryDomain.create(url)) }
        }
    }
}
