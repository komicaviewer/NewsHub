package com.twkevinzhang.newshub.repo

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
import com.twkevinzhang.marketplace.RepositoryAccessCredential
import com.twkevinzhang.marketplace.RepositoryCredentialStore
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomains

class RepoRepositoryRemoveTest {
    @get:Rule val folder = TemporaryFolder()

    private class Credentials : RepositoryCredentialStore {
        val deleted = mutableListOf<String>()
        override suspend fun getCredential(domainId: String): RepositoryAccessCredential? = null
        override suspend fun saveCredential(domainId: String, credential: RepositoryAccessCredential) = Unit
        override suspend fun deleteCredential(domainId: String) { deleted += domainId }
    }

    private val credentials = Credentials()

    private fun repository() = RepoRepositoryImpl(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.Unconfined)) { folder.newFile("repo.preferences_pb") },
        CoroutineScope(Dispatchers.Unconfined),
        credentials,
    )

    private val url = "https://github.com/komicaviewer/private-extensions"

    @Test fun `a removed source disappears with its credential and can be added again`() = runBlocking {
        val repository = repository()
        val first = RepositoryDomain.create(url)
        repository.addRepositoryDomain(first)

        repository.removeRepositoryDomain(first.id)

        assertEquals(listOf(first.id), credentials.deleted)
        assertEquals(emptyList<RepositoryDomain>(), repository.getRepositoryDomains().first().filter { it.id == first.id })
        val second = RepositoryDomain.create(url)
        repository.addRepositoryDomain(second)
        assertEquals(listOf(second.id), repository.getRepositoryDomains().first().filter { it.canonicalBaseUrl == second.canonicalBaseUrl }.map { it.id })
    }

    @Test fun `the built-in source cannot be removed`() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository().removeRepositoryDomain(RepositoryDomains.OFFICIAL_ID) }
        }
    }

    @Test fun `an active source still rejects the same url`() {
        val repository = repository()
        runBlocking { repository.addRepositoryDomain(RepositoryDomain.create(url)) }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.addRepositoryDomain(RepositoryDomain.create(url)) }
        }
    }
}
