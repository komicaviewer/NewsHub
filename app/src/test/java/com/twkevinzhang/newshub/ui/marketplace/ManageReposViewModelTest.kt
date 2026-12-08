package com.twkevinzhang.newshub.ui.marketplace

import okhttp3.OkHttpClient
import com.twkevinzhang.newshub.github.GitHubAccountSession
import com.twkevinzhang.newshub.github.GitHubHttp
import com.twkevinzhang.newshub.github.GitHubOAuthClient
import com.twkevinzhang.newshub.github.GitHubRepositoryCatalog
import com.twkevinzhang.newshub.github.MemoryGitHubVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.twkevinzhang.marketplace.MarketplaceRepository
import com.twkevinzhang.marketplace.RepositoryAccessCredential
import com.twkevinzhang.marketplace.RepositoryAccessDescriptor
import com.twkevinzhang.marketplace.RepositoryAccessFailureReason
import com.twkevinzhang.marketplace.RepositoryAccessKind
import com.twkevinzhang.marketplace.RepositoryAccessRequiredException
import com.twkevinzhang.marketplace.RepositoryCredentialBinding
import com.twkevinzhang.marketplace.RepositoryCredentialStore
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState
import com.twkevinzhang.marketplace.data.ExtensionInfo
import com.twkevinzhang.marketplace.data.InstallState
import com.twkevinzhang.marketplace.data.RepoMetadata
import com.twkevinzhang.newshub.github.GitHubRepo
import com.twkevinzhang.newshub.repo.RepoRepository
import com.twkevinzhang.newshub.repo.RepositoryAccessStatusStore
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ManageReposViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `public repository is validated then added directly`() = runTest {
        val repo = FakeRepoRepository()
        val credentials = FakeCredentialStore()
        val marketplace = FakeMarketplaceRepository()
        val viewModel = viewModel(repo, marketplace, credentials)

        viewModel.onAddRepoUrlChanged("https://repo.example.test/extensions")
        assertTrue(repo.domains.value.isEmpty())
        viewModel.addRepository()
        advanceUntilIdle()

        val domain = repo.domains.value.single()
        assertEquals("https://repo.example.test/extensions", domain.canonicalBaseUrl)
        assertEquals(RepositoryDomainState.ACTIVE, domain.state)
        assertEquals(domain, marketplace.validated)
        assertEquals(null, marketplace.validatedCredential)
        assertEquals(AddRepoValidationState.Success(domain), viewModel.validationState.value)
        assertEquals("", viewModel.addRepoUrl.value)
    }

    @Test
    fun `unreadable repository is not added`() = runTest {
        val repo = FakeRepoRepository()
        val marketplace = FakeMarketplaceRepository().apply { failValidation = true }
        val viewModel = viewModel(repo, marketplace, FakeCredentialStore())

        viewModel.onAddRepoUrlChanged("https://repo.example.test/extensions")
        viewModel.addRepository()
        advanceUntilIdle()

        assertTrue(repo.domains.value.isEmpty())
        assertTrue(viewModel.validationState.value is AddRepoValidationState.Error)
    }

    @Test
    fun `private GitHub token is validated then stored for the new repository`() = runTest {
        val repo = FakeRepoRepository()
        val credentials = FakeCredentialStore()
        val marketplace = FakeMarketplaceRepository()
        val viewModel = viewModel(repo, marketplace, credentials)

        viewModel.onAccessKindChanged(RepositoryAccessKind.GITHUB_CONTENTS)
        viewModel.onAddRepoUrlChanged("https://github.com/example/private-extensions")
        viewModel.onGithubTokenChanged("github-secret-token")
        viewModel.addRepository()
        advanceUntilIdle()

        val domain = repo.domains.value.single()
        assertEquals(RepositoryAccessKind.GITHUB_CONTENTS, domain.access.kind)
        assertEquals(RepositoryCredentialBinding.MANUAL_PAT, domain.access.credentialBinding)
        assertEquals("github-secret-token", marketplace.validatedCredential?.raw())
        assertEquals("github-secret-token", credentials.values.getValue(domain.id).raw())
        assertEquals("", viewModel.githubToken.value)
    }

    @Test
    fun `rejected GitHub token stores nothing`() = runTest {
        val repo = FakeRepoRepository()
        val credentials = FakeCredentialStore()
        val marketplace = FakeMarketplaceRepository().apply { rejectAccess = true }
        val viewModel = viewModel(repo, marketplace, credentials)

        viewModel.onAccessKindChanged(RepositoryAccessKind.GITHUB_CONTENTS)
        viewModel.onAddRepoUrlChanged("https://github.com/example/private-extensions")
        viewModel.onGithubTokenChanged("rejected-token")
        viewModel.addRepository()
        advanceUntilIdle()

        assertTrue(repo.domains.value.isEmpty())
        assertTrue(credentials.values.isEmpty())
        assertTrue(viewModel.validationState.value is AddRepoValidationState.AccessRequired)
        assertEquals("", viewModel.githubToken.value)
    }

    @Test
    fun `domain persistence failure removes the saved credential`() = runTest {
        val repo = FakeRepoRepository(failAdd = true)
        val credentials = FakeCredentialStore()
        val viewModel = viewModel(repo, FakeMarketplaceRepository(), credentials)

        viewModel.onAccessKindChanged(RepositoryAccessKind.GITHUB_CONTENTS)
        viewModel.onAddRepoUrlChanged("https://github.com/example/private-extensions")
        viewModel.onGithubTokenChanged("temporary-secret")
        viewModel.addRepository()
        advanceUntilIdle()

        assertTrue(repo.domains.value.isEmpty())
        assertTrue(credentials.values.isEmpty())
        assertTrue(viewModel.validationState.value is AddRepoValidationState.Error)
    }

    @Test
    fun `account selection uses default branch and directory`() = runTest {
        val repo = FakeRepoRepository()
        val marketplace = FakeMarketplaceRepository()
        val viewModel = viewModel(repo, marketplace, FakeCredentialStore())
        viewModel.selectGitHubRepository(GitHubRepo(1, "org", "ext", "release/stable", true, null),
            RepositoryAccessCredential.githubToken("token"))
        viewModel.onRepositoryDirectoryChanged("套件/repo")
        viewModel.addRepository()
        advanceUntilIdle()

        val access = repo.domains.value.single().access
        assertEquals("release/stable", access.revision)
        assertEquals("套件/repo", access.repositoryPath)
        assertEquals(RepositoryCredentialBinding.GITHUB_ACCOUNT, access.credentialBinding)
    }

    @Test
    fun `logout after DataStore commit rolls back the persisted source`() = runTest {
        val lifetime = kotlinx.coroutines.Job()
        val repo = FakeRepoRepository(afterAdd = { lifetime.cancel() })
        val viewModel = viewModel(repo, FakeMarketplaceRepository(), FakeCredentialStore())
        viewModel.selectGitHubRepository(GitHubRepo(1, "org", "ext", "main", true, null),
            RepositoryAccessCredential.githubToken("token").leased(lifetime) {})
        viewModel.addRepository()
        advanceUntilIdle()

        assertTrue(repo.domains.value.isEmpty())
    }

    @Test
    fun `ended login cannot add an existing account selection`() = runTest {
        val repo = FakeRepoRepository()
        val viewModel = viewModel(repo, FakeMarketplaceRepository(), FakeCredentialStore())
        val lifetime = kotlinx.coroutines.Job()
        viewModel.selectGitHubRepository(GitHubRepo(1, "org", "ext", "main", true, null),
            RepositoryAccessCredential.githubToken("token").leased(lifetime) {})
        lifetime.cancel()
        viewModel.addRepository()
        advanceUntilIdle()

        assertTrue(repo.domains.value.isEmpty())
    }

    @Test
    fun `replacement token is verified before save and rejected token is discarded`() = runTest {
        val domain = RepositoryDomain(
            "88888888-8888-4888-8888-888888888888",
            "https://github.com/example/private-extensions",
            access = RepositoryAccessDescriptor.githubContents(),
        )
        val repo = FakeRepoRepository().apply { domains.value = listOf(domain) }
        val credentials = FakeCredentialStore()
        val marketplace = FakeMarketplaceRepository().apply { rejectAccess = true }
        val viewModel = viewModel(repo, marketplace, credentials)
        credentials.saveCredential(domain.id, RepositoryAccessCredential.githubToken("old-token"))

        viewModel.beginReauthorization(domain.id)
        viewModel.onReplacementTokenChanged("rejected-token")
        viewModel.confirmReauthorization()
        advanceUntilIdle()

        assertEquals("old-token", credentials.values.getValue(domain.id).raw())
        val state = viewModel.reauthorizationState.value as RepositoryReauthorizationState.Editing
        assertEquals("", state.token)
        assertTrue(state.errorMessage?.contains("拒絕") == true)
    }

    private fun viewModel(
        repo: RepoRepository,
        marketplace: MarketplaceRepository,
        credentials: RepositoryCredentialStore,
    ) = ManageReposViewModel(
        repo, marketplace, credentials, RepositoryAccessStatusStore(),
        GitHubAccountSession(
            GitHubOAuthClient(GitHubHttp(OkHttpClient()), "client"),
            GitHubRepositoryCatalog(GitHubHttp(OkHttpClient())),
            MemoryGitHubVault(),
        ),
    )

    private class FakeRepoRepository(private val failAdd: Boolean = false, val afterAdd: () -> Unit = {}) : RepoRepository {
        val domains = MutableStateFlow<List<RepositoryDomain>>(emptyList())
        override fun getRepositoryDomains(): Flow<List<RepositoryDomain>> = domains
        override suspend fun addRepositoryDomain(domain: RepositoryDomain) {
            if (failAdd) error("DataStore unavailable")
            domains.value += domain
            afterAdd()
        }
        override suspend fun discardUncommittedRepositoryDomain(domainId: String) {
            domains.value = domains.value.filterNot { it.id == domainId }
        }
        override suspend fun setRepositoryDomainState(domainId: String, state: RepositoryDomainState) {
            domains.value = domains.value.map { if (it.id == domainId) it.copy(state = state) else it }
        }
        override suspend fun removeRepositoryDomain(domainId: String) {
            domains.value = domains.value.filterNot { it.id == domainId }
        }
        override suspend fun addRepoUrl(url: String) = Unit
        override suspend fun removeRepoUrl(url: String) = Unit
    }

    private class FakeCredentialStore : RepositoryCredentialStore {
        val values = mutableMapOf<String, RepositoryAccessCredential>()
        override suspend fun getCredential(domainId: String) = values[domainId]
        override suspend fun saveCredential(domainId: String, credential: RepositoryAccessCredential) {
            values[domainId] = credential
        }
        override suspend fun deleteCredential(domainId: String) {
            values.remove(domainId)
        }
    }

    private class FakeMarketplaceRepository : MarketplaceRepository {
        var validated: RepositoryDomain? = null
        var validatedCredential: RepositoryAccessCredential? = null
        var rejectAccess = false
        var failValidation = false

        override suspend fun validateRepository(domain: RepositoryDomain, credential: RepositoryAccessCredential?) {
            credential?.ensureCurrent()
            if (rejectAccess) throw RepositoryAccessRequiredException(
                domain.id,
                RepositoryAccessFailureReason.CREDENTIAL_REJECTED,
            )
            if (failValidation) throw java.io.IOException("index.min.json not found")
            validated = domain
            validatedCredential = credential
        }
        override suspend fun fetchRepoMetadata(domain: RepositoryDomain): RepoMetadata = error("unused")
        override suspend fun fetchExtensions(domain: RepositoryDomain): List<ExtensionInfo> = error("unused")
        override fun getInstallState(info: ExtensionInfo) = InstallState.NOT_INSTALLED
        override suspend fun downloadApk(domain: RepositoryDomain, info: ExtensionInfo): File = error("unused")
    }

    private fun RepositoryAccessCredential.raw(): String = withSecret { it }
}
