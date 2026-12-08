package com.twkevinzhang.newshub.github

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.twkevinzhang.marketplace.RepositoryAccessCredential

data class GitHubSessionState(val account: GitHubAccount? = null, val userCode: String? = null,
    val verificationUri: String? = null, val expiresAt: Long? = null, val busy: Boolean = false, val error: String? = null)

private const val ACCOUNT_ATTEMPTS = 60
private const val RETRY_MILLIS = 5_000L

class GitHubAccountSession(private val oauth: GitHubOAuthClient, private val catalog: GitHubRepositoryCatalog,
    private val vault: GitHubAccountStorage, private val now: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private var stored: GitHubStoredAccount? = vault.read()?.let { restored ->
        if (restored.expiresAt == null || restored.expiresAt > now()) restored
        else { vault.recordEvent("restore:expired"); null }
    }
    private var lifetime: Job = SupervisorJob()
    private var loginJob: Job? = null
    private var epoch = 0L
    val configured get() = oauth.clientId.isNotBlank()
    val generation get() = synchronized(lock) { epoch }
    private val _state = MutableStateFlow(GitHubSessionState(account = stored?.account))
    val state = _state.asStateFlow()

    suspend fun login() {
        val job = currentCoroutineContext()[Job]
        val stamp = synchronized(lock) {
            loginJob?.cancel(); loginJob = job; ++epoch
            _state.value = GitHubSessionState(busy = true)
            epoch
        }
        try {
            val challenge = oauth.start()
            synchronized(lock) {
                check(stamp == epoch)
                _state.value = GitHubSessionState(userCode = challenge.userCode, verificationUri = challenge.verificationUri,
                    expiresAt = challenge.expiresAt, busy = true)
            }
            val token = oauth.awaitAuthorization(challenge)
            val account = readAccount(token.credential, challenge.expiresAt)
            currentCoroutineContext().ensureActive()
            synchronized(lock) {
                check(stamp == epoch)
                val value = GitHubStoredAccount(account, token.credential, token.expiresAt)
                vault.write(value)
                lifetime.cancel(); lifetime = SupervisorJob()
                stored = value
                _state.value = GitHubSessionState(account = account)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            synchronized(lock) { if (stamp == epoch) _state.value = GitHubSessionState(error = if (e is GitHubFailure) e.message else "無法登入 GitHub，請重試。") }
        } finally { synchronized(lock) { if (loginJob === job) loginJob = null } }
    }

    /** The token is already issued, so a dropped request must not discard the authorization. */
    private suspend fun readAccount(credential: RepositoryAccessCredential, deadline: Long): GitHubAccount {
        var attempt = 1
        while (true) {
            try { return catalog.getAccount(credential) }
            catch (e: GitHubFailure) {
                if (!e.transient || attempt++ >= ACCOUNT_ATTEMPTS || now() + RETRY_MILLIS >= deadline) throw e
                delay(RETRY_MILLIS)
            }
        }
    }

    fun cancelLogin() = synchronized(lock) {
        ++epoch; loginJob?.cancel(); loginJob = null
        _state.value = GitHubSessionState(account = stored?.account)
    }

    fun logout() = clearSession("logout:user")

    private fun clearSession(reason: String) = synchronized(lock) {
        vault.recordEvent(reason)
        ++epoch; lifetime.cancel(); loginJob?.cancel(); loginJob = null
        stored = null
        _state.value = GitHubSessionState()
        vault.clear()
    }

    fun currentCredential(): RepositoryAccessCredential? = synchronized(lock) {
        val value = stored ?: return@synchronized null
        if (value.expiresAt != null && value.expiresAt <= now()) {
            clearSession("logout:expired"); _state.value = GitHubSessionState(error = "GitHub 登入已到期，請重新登入。")
            return@synchronized null
        }
        val stamp = epoch
        value.credential.leased(lifetime) {
            synchronized(lock) {
                check(stamp == epoch && stored === value && (value.expiresAt == null || value.expiresAt > now())) { "GitHub login expired" }
            }
        }
    }
}
