package com.twkevinzhang.newshub.ui.marketplace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import com.twkevinzhang.extension_loader.ExtensionManager
import com.twkevinzhang.extension_loader.LocalExtension
import com.twkevinzhang.marketplace.MarketplaceRepository
import com.twkevinzhang.marketplace.RepositoryAccessRequiredException
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState
import com.twkevinzhang.marketplace.data.ExtensionInfo
import com.twkevinzhang.marketplace.data.InstallState
import com.twkevinzhang.marketplace.data.InstallStep
import com.twkevinzhang.marketplace.data.RepoMetadata
import com.twkevinzhang.newshub.repo.RepoRepository
import com.twkevinzhang.newshub.repo.RepositoryAccessStatusStore
import javax.inject.Inject

data class RepoGroup(
    val domain: RepositoryDomain,
    val metadata: RepoMetadata,
    val extensions: List<ExtensionInfo>,
)

/**
 * Installed packages that no remote index lists; those already show inside their repository group.
 * A refresh clears the groups before fetching, so until some arrive nothing counts as local-only.
 */
internal fun localOnly(local: List<LocalExtension>, groups: List<RepoGroup>, loading: Boolean): List<LocalExtension> {
    if (loading && groups.isEmpty()) return emptyList()
    val listed = groups.flatMapTo(mutableSetOf()) { group -> group.extensions.map(ExtensionInfo::id) }
    return local.filterNot { it.pkgName in listed }
}

internal fun showsEmptyState(local: List<LocalExtension>, groups: List<RepoGroup>): Boolean =
    local.isEmpty() && groups.isEmpty()

@HiltViewModel
class MarketplaceViewModel @Inject constructor(
    private val marketplaceRepository: MarketplaceRepository,
    private val repoRepository: RepoRepository,
    private val extensionManager: ExtensionManager,
    private val accessStatusStore: RepositoryAccessStatusStore,
) : ViewModel() {

    private val activeDomains = repoRepository.getRepositoryDomains()
        .map { domains -> domains.filter { it.state == RepositoryDomainState.ACTIVE } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 已安裝的 extension package names，供 UI 做 reactive recomposition key */
    val installedPackageNames = extensionManager.installedExtensions
        .map { list -> list.map { it.pkgName }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet<String>())

    private val _repoGroups = MutableStateFlow<List<RepoGroup>>(emptyList())
    val repoGroups = _repoGroups.asStateFlow()


    /** pkg → install step */
    private val _installSteps = MutableStateFlow<Map<String, InstallStep>>(emptyMap())
    val installSteps = _installSteps.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    val localExtensions = combine(extensionManager.localExtensions, _repoGroups, _isLoading, ::localOnly)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    init {
        viewModelScope.launch {
            activeDomains.collect { refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _isLoading.value = true
            _repoGroups.value = emptyList()
            try {
                val domains = activeDomains.value
                if (domains.isEmpty()) return@launch
                val groups = domains.mapNotNull { domain ->
                    try {
                        val metadata = marketplaceRepository.fetchRepoMetadata(domain)
                        val extensions = marketplaceRepository.fetchExtensions(domain)
                        accessStatusStore.clear(domain.id)
                        RepoGroup(domain = domain, metadata = metadata, extensions = extensions)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: RepositoryAccessRequiredException) {
                        accessStatusStore.requireAccess(domain.id)
                        _error.value = "私人來源需要重新授權，請前往管理來源更新 token。"
                        null
                    } catch (e: Exception) {
                        _error.value = "Failed to load ${domain.canonicalBaseUrl}: ${e.message}"
                        null
                    }
                }
                _repoGroups.value = groups
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = "Failed to load marketplace: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun getInstallState(info: ExtensionInfo): InstallState =
        marketplaceRepository.getInstallState(info)

    fun install(info: ExtensionInfo) {
        viewModelScope.launch {
            setStep(info.id, InstallStep.DOWNLOADING)
            try {
                val domain = _repoGroups.value.first { it.domain.id == info.repositoryDomainId }.domain
                marketplaceRepository.withRepositoryAccess(domain) {
                    val apkFile = marketplaceRepository.downloadApk(domain, info)
                    try {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        setStep(info.id, InstallStep.INSTALLING)
                        extensionManager.installExtension(apkFile)
                    } catch (error: Exception) { apkFile.delete(); throw error }
                }
                setStep(info.id, InstallStep.IDLE)
            } catch (e: CancellationException) {
                setStep(info.id, InstallStep.IDLE)
                throw e
            } catch (e: RepositoryAccessRequiredException) {
                e.domainId?.let(accessStatusStore::requireAccess)
                setStep(info.id, InstallStep.ERROR)
                _error.value = "私人來源需要重新授權，請前往管理來源更新 token。"
            } catch (e: Exception) {
                setStep(info.id, InstallStep.ERROR)
                _error.value = "Failed to install ${info.name}: ${e.message}"
            }
        }
    }

    fun uninstall(pkg: String) {
        extensionManager.uninstallExtension(pkg)
    }

    fun addRepo(url: String) {
        viewModelScope.launch {
            try {
                marketplaceRepository.validateRepository(RepositoryDomain.create(url), credential = null)
                repoRepository.addRepoUrl(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = "Invalid repo URL: ${e.message}"
            }
        }
    }

    fun removeRepo(url: String) {
        viewModelScope.launch { repoRepository.removeRepoUrl(url) }
    }

    fun clearError() { _error.value = null }

    private fun setStep(pkg: String, step: InstallStep) {
        _installSteps.update { it + (pkg to step) }
    }
}
