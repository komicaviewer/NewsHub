package com.twkevinzhang.newshub.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.twkevinzhang.marketplace.RepositoryAccessDescriptor
import com.twkevinzhang.marketplace.RepositoryAccessKind
import com.twkevinzhang.marketplace.RepositoryCredentialBinding
import com.twkevinzhang.marketplace.RepositoryCredentialStore
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState
import com.twkevinzhang.marketplace.RepositoryDomains
import com.twkevinzhang.newshub.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Named

private val LEGACY_REPO_URLS_KEY = stringSetPreferencesKey("repo_urls")
// The key name predates the removal of signed repository metadata; it is kept so saved repositories survive.
private val REPOSITORY_DOMAINS_KEY = stringPreferencesKey("repository_trust_domains_v1")
private const val LEGACY_OFFICIAL_REPO_URL = "https://github.com/komicaviewer/extensions"

class RepoRepositoryImpl @Inject constructor(
    @Named("repoDataStore") private val dataStore: DataStore<Preferences>,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val credentialStore: RepositoryCredentialStore,
) : RepoRepository {
    init {
        applicationScope.launch { migrateLegacyRepositoryUrls() }
    }

    override fun getRepositoryDomains(): Flow<List<RepositoryDomain>> =
        dataStore.data.map(::currentDomains)

    override suspend fun addRepositoryDomain(domain: RepositoryDomain) {
        require(!domain.isBuiltin) { "The built-in repository cannot be added" }
        require(domain.state == RepositoryDomainState.ACTIVE) { "New repository must be active" }
        dataStore.edit { preferences ->
            val current = currentDomains(preferences)
            require(current.none { it.id == domain.id }) { "Repository id already exists" }
            require(current.none { it.canonicalBaseUrl == domain.canonicalBaseUrl }) {
                "Repository source already exists"
            }
            preferences[REPOSITORY_DOMAINS_KEY] = encodeRepositoryDomains(current + domain)
        }
    }

    override suspend fun discardUncommittedRepositoryDomain(domainId: String) {
        require(domainId != RepositoryDomains.OFFICIAL_ID)
        dataStore.edit { preferences ->
            preferences[REPOSITORY_DOMAINS_KEY] = encodeRepositoryDomains(
                currentDomains(preferences).filterNot { it.id == domainId },
            )
        }
    }

    override suspend fun setRepositoryDomainState(domainId: String, state: RepositoryDomainState) {
        dataStore.edit { preferences ->
            val current = currentDomains(preferences)
            val domain = current.singleOrNull { it.id == domainId }
                ?: error("Unknown repository source")
            require(!domain.isBuiltin) { "The built-in repository cannot be changed" }
            preferences[REPOSITORY_DOMAINS_KEY] = encodeRepositoryDomains(
                current.map { if (it.id == domainId) it.copy(state = state) else it },
            )
        }
    }

    override suspend fun removeRepositoryDomain(domainId: String) {
        require(domainId != RepositoryDomains.OFFICIAL_ID) { "The built-in repository cannot be removed" }
        // Delete the credential first so a storage failure cannot leave a secret behind a removed source.
        credentialStore.deleteCredential(domainId)
        dataStore.edit { preferences ->
            val current = currentDomains(preferences)
            check(current.any { it.id == domainId }) { "Unknown repository source" }
            preferences[REPOSITORY_DOMAINS_KEY] = encodeRepositoryDomains(current.filterNot { it.id == domainId })
        }
    }

    override suspend fun addRepoUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        if (normalized == LEGACY_OFFICIAL_REPO_URL || normalized == RepositoryDomains.OFFICIAL_BASE_URL) return
        addRepositoryDomain(RepositoryDomain.create(url))
    }

    override suspend fun removeRepoUrl(url: String) {
        val domain = getRepositoryDomains().first().singleOrNull {
            it.canonicalBaseUrl == url.trim().trimEnd('/')
        } ?: return
        if (!domain.isBuiltin) {
            removeRepositoryDomain(domain.id)
        }
    }

    private suspend fun migrateLegacyRepositoryUrls() {
        dataStore.edit { preferences ->
            if (preferences[REPOSITORY_DOMAINS_KEY] == null) {
                preferences[REPOSITORY_DOMAINS_KEY] = encodeRepositoryDomains(listOf(RepositoryDomains.official))
            }
            if (preferences[LEGACY_REPO_URLS_KEY]?.contains(LEGACY_OFFICIAL_REPO_URL) == true) {
                preferences[LEGACY_REPO_URLS_KEY] = setOf(LEGACY_OFFICIAL_REPO_URL)
            }
        }
    }

    private fun currentDomains(preferences: Preferences): List<RepositoryDomain> =
        (preferences[REPOSITORY_DOMAINS_KEY]?.let(::decodeRepositoryDomains).orEmpty()
            .filterNot(RepositoryDomain::isBuiltin)) + RepositoryDomains.official
}

internal fun encodeRepositoryDomains(domains: Collection<RepositoryDomain>): String =
    JsonArray().apply {
        domains.sortedBy(RepositoryDomain::id).forEach { domain ->
            add(JsonObject().apply {
                addProperty("id", domain.id)
                addProperty("canonicalBaseUrl", domain.canonicalBaseUrl)
                addProperty("state", domain.state.name)
                addProperty("accessKind", domain.access.kind.name)
                addProperty("accessBinding", domain.access.credentialBinding.name)
                addProperty("repositoryPath", domain.access.repositoryPath)
                domain.access.revision?.let { addProperty("accessRevision", it) }
            })
        }
    }.toString()

/**
 * Entries written before signed metadata was removed also carry trust mode, root threshold and
 * root key fields; those are ignored. An unreadable entry is skipped instead of hiding
 * every other repository.
 */
internal fun decodeRepositoryDomains(value: String): List<RepositoryDomain> {
    val array = runCatching { JsonParser.parseString(value).asJsonArray }.getOrNull() ?: return emptyList()
    return array.mapNotNull { element ->
        runCatching {
            val item = element.asJsonObject
            // Revoking was replaced by removing; a source revoked by an older version is gone.
            check(item.get("state")?.asString != "REVOKED") { "Revoked source" }
            val accessKind = item.get("accessKind")?.asString?.let(RepositoryAccessKind::valueOf)
                ?: RepositoryAccessKind.PUBLIC_HTTPS
            RepositoryDomain(
                id = item.get("id").asString,
                canonicalBaseUrl = item.get("canonicalBaseUrl").asString,
                state = item.get("state")?.asString.toDomainState(),
                access = RepositoryAccessDescriptor(
                    kind = accessKind,
                    revision = item.get("accessRevision")?.asString,
                    repositoryPath = item.get("repositoryPath")?.asString ?: "",
                    credentialBinding = item.get("accessBinding")?.asString?.let(RepositoryCredentialBinding::valueOf)
                        ?: if (accessKind == RepositoryAccessKind.GITHUB_CONTENTS) RepositoryCredentialBinding.MANUAL_PAT
                        else RepositoryCredentialBinding.NONE,
                ),
            )
        }.getOrNull()
    }.distinctBy(RepositoryDomain::id).distinctBy(RepositoryDomain::canonicalBaseUrl)
}

/** EXPIRED was derived from signed metadata expiry, not a user decision, so it reads as ACTIVE. */
private fun String?.toDomainState(): RepositoryDomainState = when (this) {
    RepositoryDomainState.SUSPENDED.name -> RepositoryDomainState.SUSPENDED
    else -> RepositoryDomainState.ACTIVE
}
