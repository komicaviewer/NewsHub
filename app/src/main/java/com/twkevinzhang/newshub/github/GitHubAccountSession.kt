package com.twkevinzhang.newshub.github

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.twkevinzhang.marketplace.RepositoryAccessCredential

data class GitHubSessionState(val account: GitHubAccount? = null, val userCode: String? = null,
    val verificationUri: String? = null, val expiresAt: Long? = null, val busy: Boolean = false, val error: String? = null)

private const val ACCOUNT_ATTEMPTS = 60
private const val RETRY_MILLIS = 5_000L
/** Renew early enough that a request started now is not cut off by the access token expiring. */
private const val REFRESH_MARGIN_MILLIS = 5 * 60_000L

class GitHubAccountSession(private val oauth: GitHubOAuthClient, private val catalog: GitHubRepositoryCatalog,
    private val vault: GitHubAccountStorage, private val now: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private var stored: GitHubStoredAccount? = vault.read()?.let { restored ->
        if (restored.expiresAt == null || restored.expiresAt > now() || restored.canRefresh()) restored
        else { vault.recordEvent("restore:expired"); null }
    }
    private var lifetime: Job = SupervisorJob()
    private var loginJob: Job? = null
    private var epoch = 0L
    private val refreshLock = Mutex()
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
                val value = GitHubStoredAccount(account, token.credential, token.expiresAt, token.refreshToken, token.refreshExpiresAt)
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

    private fun GitHubStoredAccount.canRefresh() = refreshToken != null && (refreshExpiresAt == null || refreshExpiresAt > now())
    private fun GitHubStoredAccount.dueForRefresh() = canRefresh() && expiresAt != null && expiresAt - now() <= REFRESH_MARGIN_MILLIS

    /** Renews the access token first when it is about to expire; use this wherever a coroutine is available. */
    suspend fun credential(): RepositoryAccessCredential? {
        refreshIfDue()
        return currentCredential()
    }

    /**
     * The refresh token is single-use, so once the request is sent the rotated pair must be stored even if
     * the caller goes away. Only a definitive rejection logs out; transient failures keep the login.
     */
    private suspend fun refreshIfDue() {
        if (synchronized(lock) { stored?.dueForRefresh() } != true) return
        withContext(NonCancellable) {
            refreshLock.withLock {
                val (current, stamp) = synchronized(lock) { stored?.takeIf { it.dueForRefresh() } to epoch }
                if (current == null) return@withLock
                try {
                    val token = oauth.refresh(current.refreshToken!!)
                    synchronized(lock) {
                        if (stored !== current || stamp != epoch) return@synchronized
                        val next = GitHubStoredAccount(current.account, token.credential, token.expiresAt, token.refreshToken, token.refreshExpiresAt)
                        stored = next
                        try { vault.write(next) } catch (e: Exception) { vault.recordEvent("refresh:unsaved:${e.javaClass.simpleName}") }
                    }
                } catch (e: GitHubFailure) {
                    if (e.kind == "bad_refresh_token" || e.status == 401) synchronized(lock) {
                        if (stored === current) {
                            clearSession("logout:refresh-rejected:${e.kind}")
                            _state.value = GitHubSessionState(error = "GitHub 登入已到期，請重新登入。")
                        }
                    } else vault.recordEvent("refresh:failed:${e.kind}")
                } catch (e: Exception) { vault.recordEvent("refresh:failed:${e.javaClass.simpleName}") }
            }
        }
    }

    fun currentCredential(): RepositoryAccessCredential? = synchronized(lock) {
        val value = stored ?: return@synchronized null
        if (value.expiresAt != null && value.expiresAt <= now()) {
            // Not an expiry yet: credential() will renew it.
            if (value.canRefresh()) return@synchronized null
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
