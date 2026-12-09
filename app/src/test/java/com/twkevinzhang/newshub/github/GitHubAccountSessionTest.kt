package com.twkevinzhang.newshub.github

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import com.twkevinzhang.marketplace.RepositoryAccessCredential

class GitHubAccountSessionTest {
    @Test fun `logout discards a late device authorization response`() = runTest {
        val tokenRequested = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val json = if (chain.request().url.encodedPath.endsWith("device/code"))
                """{"device_code":"secret-code","user_code":"ABCD-EFGH","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}"""
            else {
                tokenRequested.complete(Unit)
                check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                """{"access_token":"late-token","token_type":"bearer","scope":"repo"}"""
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(json.toResponseBody()).build()
        }.build()
        val http = GitHubHttp(client)
        val vault = MemoryGitHubVault()
        val session = GitHubAccountSession(GitHubOAuthClient(http, "client", { testScheduler.currentTime }), GitHubRepositoryCatalog(http), vault)
        val login = launch { session.login() }
        tokenRequested.await()
        session.logout(); release.countDown(); login.join()
        assertNull(vault.value)
        assertNull(session.state.value.account)
    }

    @Test fun `login survives network loss while polling and reading the account`() = runTest {
        var polls = 0
        var userReads = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            val json = when {
                path.endsWith("device/code") ->
                    """{"device_code":"secret-code","user_code":"ABCD-EFGH","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}"""
                path.endsWith("access_token") -> {
                    if (++polls == 1) throw java.io.IOException("blocked")
                    """{"access_token":"token","token_type":"bearer","scope":"repo"}"""
                }
                else -> {
                    if (++userReads == 1) throw java.io.IOException("blocked")
                    """{"id":1,"login":"alice"}"""
                }
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(json.toResponseBody()).build()
        }.build()
        val http = GitHubHttp(client)
        val vault = MemoryGitHubVault()
        val session = GitHubAccountSession(GitHubOAuthClient(http, "client", { testScheduler.currentTime }),
            GitHubRepositoryCatalog(http), vault, { testScheduler.currentTime })
        session.login()
        assertNull(session.state.value.error)
        assertEquals("alice", session.state.value.account?.login)
        assertEquals(2, polls)
        assertEquals(2, userReads)
    }

    @Test fun `expired restored token is cleared on first attempted read`() = runTest {
        val vault = MemoryGitHubVault()
        vault.value = GitHubStoredAccount(GitHubAccount(1, "alice"), RepositoryAccessCredential.githubToken("secret"), 10)
        var now = 0L
        val http = GitHubHttp(OkHttpClient())
        val session = GitHubAccountSession(GitHubOAuthClient(http, "client"), GitHubRepositoryCatalog(http), vault, { now })
        now = 11
        assertNull(session.currentCredential())
        assertNull(vault.value)
        assertNull(session.state.value.account)
        assertEquals(listOf("logout:expired"), vault.events)
    }

    @Test fun `manual logout records its reason`() = runTest {
        val vault = MemoryGitHubVault()
        vault.value = GitHubStoredAccount(GitHubAccount(1, "alice"), RepositoryAccessCredential.githubToken("secret"), null)
        val http = GitHubHttp(OkHttpClient())
        val session = GitHubAccountSession(GitHubOAuthClient(http, "client"), GitHubRepositoryCatalog(http), vault)
        session.logout()
        assertEquals(listOf("logout:user"), vault.events)
    }

    @Test fun `restored token that already expired is recorded`() = runTest {
        val vault = MemoryGitHubVault()
        vault.value = GitHubStoredAccount(GitHubAccount(1, "alice"), RepositoryAccessCredential.githubToken("secret"), 10)
        val http = GitHubHttp(OkHttpClient())
        GitHubAccountSession(GitHubOAuthClient(http, "client"), GitHubRepositoryCatalog(http), vault, { 11 })
        assertEquals(listOf("restore:expired"), vault.events)
    }
    private fun session(vault: MemoryGitHubVault, now: () -> Long, handler: (Request) -> String): GitHubAccountSession {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(handler(chain.request()).toResponseBody()).build()
        }.build()
        val http = GitHubHttp(client)
        return GitHubAccountSession(GitHubOAuthClient(http, "client", now), GitHubRepositoryCatalog(http), vault, now)
    }
    private fun renewable(expiresAt: Long, refreshExpiresAt: Long? = 1_000_000_000) = GitHubStoredAccount(GitHubAccount(1, "alice"),
        RepositoryAccessCredential.githubToken("old-access"), expiresAt, RepositoryAccessCredential.githubToken("old-refresh"), refreshExpiresAt)
    private fun form(request: Request) = (request.body as FormBody).let { b -> (0 until b.size).joinToString("&") { "${b.name(it)}=${b.value(it)}" } }
    private val renewed = """{"access_token":"new-access","refresh_token":"new-refresh","token_type":"bearer","scope":"repo","expires_in":28800,"refresh_token_expires_in":15897600}"""

    @Test fun `expired access token is renewed with the refresh token and no client secret`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(10)
        val bodies = mutableListOf<String>()
        val session = session(vault, { 11 }) { bodies += form(it); renewed }
        assertNull(session.currentCredential())
        assertNotNull(vault.value)
        assertEquals("new-access", session.credential()!!.withSecret { it })
        val saved = vault.value!!
        assertEquals("new-refresh", saved.refreshToken!!.withSecret { it })
        assertEquals(11 + 28_800_000L, saved.expiresAt)
        assertEquals(11 + 15_897_600_000L, saved.refreshExpiresAt)
        assertEquals(listOf("client_id=client&grant_type=refresh_token&refresh_token=old-refresh"), bodies)
        assertEquals("alice", session.state.value.account?.login)
    }

    @Test fun `token far from expiry is not renewed`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(100_000_000)
        var requests = 0
        val session = session(vault, { 0 }) { requests++; renewed }
        assertEquals("old-access", session.credential()!!.withSecret { it })
        assertEquals(0, requests)
    }

    @Test fun `rejected refresh token logs out`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(10)
        val session = session(vault, { 11 }) { """{"error":"bad_refresh_token"}""" }
        assertNull(session.credential())
        assertNull(vault.value)
        assertNull(session.state.value.account)
        assertEquals("GitHub 登入已到期，請重新登入。", session.state.value.error)
        assertTrue(vault.events.any { it.startsWith("logout:refresh-rejected") })
    }

    @Test fun `network failure keeps the login and renews on the next attempt`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(10)
        var offline = true
        val session = session(vault, { 11 }) { if (offline) throw java.io.IOException("offline"); renewed }
        assertNull(session.credential())
        assertEquals("old-refresh", vault.value!!.refreshToken!!.withSecret { it })
        assertEquals("alice", session.state.value.account?.login)
        offline = false
        assertEquals("new-access", session.credential()!!.withSecret { it })
    }

    @Test fun `cancelled caller does not lose the rotated refresh token`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(10)
        val requested = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val session = session(vault, { 11 }) {
            requested.complete(Unit); check(release.await(5, java.util.concurrent.TimeUnit.SECONDS)); renewed
        }
        val caller = launch { session.credential() }
        requested.await()
        caller.cancel(); release.countDown(); caller.join()
        assertEquals("new-refresh", vault.value!!.refreshToken!!.withSecret { it })
    }

    @Test fun `concurrent callers share one refresh`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(10)
        var requests = 0
        val session = session(vault, { 11 }) { requests++; renewed }
        val a = async { session.credential() }
        val b = async { session.credential() }
        assertEquals("new-access", a.await()!!.withSecret { it })
        assertEquals("new-access", b.await()!!.withSecret { it })
        assertEquals(1, requests)
    }

    @Test fun `restore keeps an expired access token while the refresh token is valid`() = runTest {
        val vault = MemoryGitHubVault(); vault.value = renewable(10, refreshExpiresAt = 20)
        assertEquals("alice", session(vault, { 11 }) { renewed }.state.value.account?.login)
        assertNull(session(vault, { 21 }) { renewed }.state.value.account)
        assertEquals(listOf("restore:expired"), vault.events)
    }

    @Test fun `login keeps the refresh token`() = runTest {
        val vault = MemoryGitHubVault()
        val session = session(vault, { testScheduler.currentTime }) { request ->
            when {
                request.url.encodedPath.endsWith("device/code") ->
                    """{"device_code":"secret-code","user_code":"ABCD-EFGH","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}"""
                request.url.encodedPath.endsWith("access_token") -> renewed
                else -> """{"id":1,"login":"alice"}"""
            }
        }
        session.login()
        assertEquals("new-refresh", vault.value!!.refreshToken!!.withSecret { it })
        assertEquals(15_897_600_000L + testScheduler.currentTime, vault.value!!.refreshExpiresAt)
    }

    @Test fun `restored credential expires and logout invalidates outstanding lease`() = runTest {
        val vault = MemoryGitHubVault()
        vault.value = GitHubStoredAccount(GitHubAccount(1, "alice"), RepositoryAccessCredential.githubToken("secret"), 10000)
        var now = 0L
        val http = GitHubHttp(okhttp3.OkHttpClient())
        val session = GitHubAccountSession(GitHubOAuthClient(http, "client"), GitHubRepositoryCatalog(http), vault, { now })
        val lease = session.currentCredential()!!
        assertEquals("alice", session.state.value.account?.login)
        session.logout()
        assertNull(vault.value)
        assertNull(session.currentCredential())
        try { lease.ensureCurrent(); fail() } catch (_: Exception) { }
        assertNull(session.state.value.account)
        assertFalse(lease.toString().contains("secret"))
    }
}

internal class MemoryGitHubVault : GitHubAccountStorage {
    var value: GitHubStoredAccount? = null
    val events = mutableListOf<String>()
    override fun recordEvent(event: String) { events += event }
    override fun read() = value
    override fun write(account: GitHubStoredAccount) { value = account }
    override fun clear() { value = null }
}
