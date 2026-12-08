package com.twkevinzhang.newshub.ui.marketplace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.twkevinzhang.marketplace.MarketplaceRepository
import com.twkevinzhang.marketplace.RepositoryAccessCredential
import com.twkevinzhang.marketplace.RepositoryAccessDescriptor
import com.twkevinzhang.marketplace.RepositoryAccessFailureReason
import com.twkevinzhang.marketplace.RepositoryAccessKind
import com.twkevinzhang.marketplace.RepositoryAccessRequiredException
import com.twkevinzhang.marketplace.RepositoryCredentialStore
import com.twkevinzhang.marketplace.RepositoryCredentialBinding
import com.twkevinzhang.marketplace.authorized
import com.twkevinzhang.newshub.github.GitHubAccount
import com.twkevinzhang.newshub.github.GitHubAccountSession
import com.twkevinzhang.newshub.github.GitHubRepo
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState
import com.twkevinzhang.newshub.repo.RepoRepository
import com.twkevinzhang.newshub.repo.RepositoryAccessStatusStore
import javax.inject.Inject

sealed class AddRepoValidationState {
    data object Idle : AddRepoValidationState()
    data object Adding : AddRepoValidationState()
    data class Error(val message: String) : AddRepoValidationState()
    data class AccessRequired(val message: String) : AddRepoValidationState()
    data class Success(val domain: RepositoryDomain) : AddRepoValidationState()
}

sealed class RepositoryReauthorizationState {
    data object Idle : RepositoryReauthorizationState()
    data class Editing(
        val domainId: String,
        val token: String = "",
        val errorMessage: String? = null,
    ) : RepositoryReauthorizationState()
    data class Verifying(val domainId: String) : RepositoryReauthorizationState()
}

@HiltViewModel
class ManageReposViewModel @Inject constructor(
    private val repoRepository: RepoRepository,
    private val marketplaceRepository: MarketplaceRepository,
    private val credentialStore: RepositoryCredentialStore,
    private val accessStatusStore: RepositoryAccessStatusStore,
    private val githubSession: GitHubAccountSession,
) : ViewModel() {
    /** Non-null only while a GitHub account is logged in. */
    val githubAccount: StateFlow<GitHubAccount?> = githubSession.state
        .map { it.account }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), githubSession.state.value.account)

    fun logoutGitHub() { githubSession.logout() }

    val githubLogin = githubSession.state
    private var githubLoginJob: Job? = null
    fun loginGitHub() { githubLoginJob?.cancel(); githubLoginJob = viewModelScope.launch { githubSession.login() } }
    fun cancelGitHubLogin() { githubSession.cancelLogin(); githubLoginJob?.cancel() }

    override fun onCleared() {
        super.onCleared()
        if (githubSession.state.value.busy) githubSession.cancelLogin()
    }

    val repositoryDomains = repoRepository.getRepositoryDomains()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _addRepoUrl = MutableStateFlow("")
    val addRepoUrl = _addRepoUrl.asStateFlow()

    private val _accessKind = MutableStateFlow(RepositoryAccessKind.PUBLIC_HTTPS)
    val accessKind = _accessKind.asStateFlow()
    private val _githubAccountMode = MutableStateFlow(false)
    val githubAccountMode = _githubAccountMode.asStateFlow()
    private val _repositoryRevision = MutableStateFlow("main")
    val repositoryRevision = _repositoryRevision.asStateFlow()
    private val _repositoryDirectory = MutableStateFlow("")
    val repositoryDirectory = _repositoryDirectory.asStateFlow()
    private var accountCredential: RepositoryAccessCredential? = null

    fun useGitHubAccount() {
        onAccessKindChanged(RepositoryAccessKind.GITHUB_CONTENTS)
        _githubAccountMode.value = true
        _addRepoUrl.value = ""
    }

    fun selectGitHubRepository(repo: GitHubRepo, credential: RepositoryAccessCredential) {
        if (_validationState.value is AddRepoValidationState.Adding) return
        addJob?.cancel()
        _accessKind.value = RepositoryAccessKind.GITHUB_CONTENTS
        _githubAccountMode.value = true
        _githubToken.value = ""
        _addRepoUrl.value = repo.url
        _repositoryRevision.value = repo.defaultBranch
        _repositoryDirectory.value = ""
        accountCredential = credential
        _validationState.value = AddRepoValidationState.Idle
    }

    fun invalidateGitHubSelection() {
        if (!_githubAccountMode.value) return
        addJob?.cancel()
        accountCredential = null; _addRepoUrl.value = ""
        _validationState.value = AddRepoValidationState.Idle
    }

    fun onRepositoryRevisionChanged(value: String) {
        addJob?.cancel()
        _repositoryRevision.value = value; _validationState.value = AddRepoValidationState.Idle
    }

    fun onRepositoryDirectoryChanged(value: String) {
        addJob?.cancel()
        _repositoryDirectory.value = value; _validationState.value = AddRepoValidationState.Idle
    }

    private val _githubToken = MutableStateFlow("")
    val githubToken = _githubToken.asStateFlow()

    val accessRequiredDomainIds = accessStatusStore.requiredDomainIds

    private val _reauthorizationState =
        MutableStateFlow<RepositoryReauthorizationState>(RepositoryReauthorizationState.Idle)
    val reauthorizationState = _reauthorizationState.asStateFlow()

    private val _validationState = MutableStateFlow<AddRepoValidationState>(AddRepoValidationState.Idle)
    val validationState = _validationState.asStateFlow()
    private var addJob: Job? = null

    fun onAddRepoUrlChanged(url: String) {
        addJob?.cancel()
        if (url != _addRepoUrl.value && _githubToken.value.isNotEmpty()) {
            _githubToken.value = ""
        }
        _addRepoUrl.value = url
        _validationState.value = AddRepoValidationState.Idle
    }

    fun onAccessKindChanged(kind: RepositoryAccessKind) {
        if (kind == _accessKind.value && !_githubAccountMode.value) return
        addJob?.cancel()
        _accessKind.value = kind
        _githubAccountMode.value = false
        accountCredential = null
        _repositoryRevision.value = "main"; _repositoryDirectory.value = ""
        _githubToken.value = ""
        _validationState.value = AddRepoValidationState.Idle
    }

    fun onGithubTokenChanged(token: String) {
        addJob?.cancel()
        _githubToken.value = token
        _validationState.value = AddRepoValidationState.Idle
    }

    fun addRepository(onSuccess: () -> Unit = {}) {
        val url = _addRepoUrl.value
        if (url.isBlank() || _validationState.value is AddRepoValidationState.Adding) return
        addJob = viewModelScope.launch { add(url, onSuccess) }
    }

    fun cancelAdd() {
        addJob?.cancel()
        _githubToken.value = ""
        _validationState.value = AddRepoValidationState.Idle
    }

    fun suspendRepository(domainId: String) = changeState(domainId, RepositoryDomainState.SUSPENDED)
    fun resumeRepository(domainId: String) = changeState(domainId, RepositoryDomainState.ACTIVE)
    fun removeRepository(domainId: String) {
        viewModelScope.launch {
            runCatching { repoRepository.removeRepositoryDomain(domainId) }
                .onSuccess { accessStatusStore.clear(domainId) }
                .onFailure { error ->
                    _validationState.value = AddRepoValidationState.Error(
                        "無法移除來源：${error.message ?: "未知錯誤"}",
                    )
                }
        }
    }

    fun beginReauthorization(domainId: String) {
        _reauthorizationState.value = RepositoryReauthorizationState.Editing(domainId)
    }

    fun onReplacementTokenChanged(token: String) {
        val current = _reauthorizationState.value as? RepositoryReauthorizationState.Editing ?: return
        _reauthorizationState.value = current.copy(token = token, errorMessage = null)
    }

    fun cancelReauthorization() {
        _reauthorizationState.value = RepositoryReauthorizationState.Idle
    }

    fun confirmReauthorization() {
        val current = _reauthorizationState.value as? RepositoryReauthorizationState.Editing ?: return
        val credential = runCatching { RepositoryAccessCredential.githubToken(current.token) }
            .getOrElse {
                _reauthorizationState.value = current.copy(token = "", errorMessage = "請輸入有效的 access token。")
                return
            }
        _reauthorizationState.value = RepositoryReauthorizationState.Verifying(current.domainId)
        viewModelScope.launch {
            try {
                val domain = repoRepository.getRepositoryDomains().first().single { it.id == current.domainId }
                marketplaceRepository.validateRepository(domain, credential)
                credentialStore.saveCredential(current.domainId, credential)
                accessStatusStore.clear(current.domainId)
                _reauthorizationState.value = RepositoryReauthorizationState.Idle
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Never put a rejected token back into UI state or interpolate it into errors.
                val message = if (error is RepositoryAccessRequiredException) {
                    when (error.reason) {
                        RepositoryAccessFailureReason.MISSING_CREDENTIAL ->
                            "請輸入 GitHub access token。"
                        RepositoryAccessFailureReason.CREDENTIAL_REJECTED ->
                            "GitHub 拒絕這個 token，請確認 Contents: read 權限。"
                        RepositoryAccessFailureReason.NOT_FOUND_OR_INACCESSIBLE ->
                            "找不到 repository 或無法存取，請檢查網址、revision 與 token。"
                    }
                } else {
                    "無法驗證新的 token，原有設定未變更。"
                }
                _reauthorizationState.value = RepositoryReauthorizationState.Editing(
                    domainId = current.domainId,
                    errorMessage = message,
                )
            }
        }
    }

    private suspend fun add(url: String, onSuccess: () -> Unit) {
        _validationState.value = AddRepoValidationState.Adding
        var added: RepositoryDomain? = null
        try {
            val access = when (_accessKind.value) {
                RepositoryAccessKind.PUBLIC_HTTPS -> RepositoryAccessDescriptor.publicHttps()
                RepositoryAccessKind.GITHUB_CONTENTS -> RepositoryAccessDescriptor.githubContents(
                    _repositoryRevision.value, _repositoryDirectory.value,
                    if (_githubAccountMode.value) RepositoryCredentialBinding.GITHUB_ACCOUNT else RepositoryCredentialBinding.MANUAL_PAT)
            }
            val credential = when (_accessKind.value) {
                RepositoryAccessKind.PUBLIC_HTTPS -> null
                RepositoryAccessKind.GITHUB_CONTENTS -> if (_githubAccountMode.value) requireNotNull(accountCredential)
                    else RepositoryAccessCredential.githubToken(_githubToken.value)
            }
            val domain = RepositoryDomain.create(url, access)
            val persist: suspend () -> Unit = {
                marketplaceRepository.validateRepository(domain, credential)
                added = domain
                if (access.credentialBinding == RepositoryCredentialBinding.MANUAL_PAT) {
                    credentialStore.saveCredential(domain.id, requireNotNull(credential))
                }
                repoRepository.addRepositoryDomain(domain)
            }
            if (credential != null) credential.authorized(persist) else persist()
            clearAddDraft()
            _validationState.value = AddRepoValidationState.Success(domain)
            onSuccess()
        } catch (error: CancellationException) {
            added?.let { cleanUpFailedAdd(it) }
            if (_githubAccountMode.value) {
                _validationState.value = AddRepoValidationState.AccessRequired("登入已結束，請重新登入並選取來源。")
            }
            throw error
        } catch (error: RepositoryAccessRequiredException) {
            added?.let { cleanUpFailedAdd(it) }
            _githubToken.value = ""
            _validationState.value = AddRepoValidationState.AccessRequired(
                if (_githubAccountMode.value) "GitHub 無法存取這個 repository，請檢查登入及組織授權。"
                else "GitHub 無法存取這個 repository。請重新輸入具備 Contents: read 權限的 token。",
            )
        } catch (error: Exception) {
            added?.let { cleanUpFailedAdd(it) }
            _githubToken.value = ""
            _validationState.value = AddRepoValidationState.Error("無法加入來源，請確認網址與來源內容後再試。")
        }
    }

    private fun changeState(domainId: String, state: RepositoryDomainState) {
        viewModelScope.launch {
            runCatching { repoRepository.setRepositoryDomainState(domainId, state) }
                .onFailure { error ->
                    _validationState.value = AddRepoValidationState.Error(
                        "無法更新來源：${error.message ?: "未知錯誤"}",
                    )
                }
        }
    }

    private fun clearAddDraft() {
        _addRepoUrl.value = ""
        _githubToken.value = ""
        _accessKind.value = RepositoryAccessKind.PUBLIC_HTTPS
        accountCredential = null; _githubAccountMode.value = false
    }

    private suspend fun cleanUpFailedAdd(domain: RepositoryDomain) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            runCatching { repoRepository.discardUncommittedRepositoryDomain(domain.id) }
            runCatching { credentialStore.deleteCredential(domain.id) }
        }
    }
}
