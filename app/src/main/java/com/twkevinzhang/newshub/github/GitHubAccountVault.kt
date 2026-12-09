package com.twkevinzhang.newshub.github

import android.content.Context
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import javax.crypto.AEADBadTagException
import android.security.keystore.KeyPermanentlyInvalidatedException
import com.twkevinzhang.marketplace.RepositoryAccessCredential
import com.twkevinzhang.newshub.security.EncryptedJsonStore

data class GitHubAccount(val id: Long, val login: String)
class GitHubStoredAccount(val account: GitHubAccount, val credential: RepositoryAccessCredential, val expiresAt: Long?,
    val refreshToken: RepositoryAccessCredential? = null, val refreshExpiresAt: Long? = null)
interface GitHubAccountStorage {
    fun read(): GitHubStoredAccount?
    fun write(account: GitHubStoredAccount)
    fun clear()
    fun recordEvent(event: String) {}
}

internal fun isPermanentVaultFailure(e: Throwable): Boolean = when (e) {
    is AEADBadTagException, is KeyPermanentlyInvalidatedException, is IllegalArgumentException,
    is JsonParseException, is IllegalStateException, is NullPointerException, is ClassCastException -> true
    else -> false
}

private const val READ_ATTEMPTS = 3
private const val READ_RETRY_MILLIS = 100L

class GitHubAccountVault(context: Context) : GitHubAccountStorage {
    private val store = EncryptedJsonStore(context, "github_account_v1", "newshub.github.account.v1", "GitHub account")
    private val diag = context.getSharedPreferences("github_account_diag", Context.MODE_PRIVATE)

    override fun read(): GitHubStoredAccount? {
        var attempt = 0
        while (true) {
            try {
                return store.read()?.let { value ->
                    val json = JsonParser.parseString(value).asJsonObject
                    GitHubStoredAccount(GitHubAccount(json.get("id").asLong, json.get("login").asString),
                        RepositoryAccessCredential.githubToken(json.get("token").asString), json.get("expiresAt")?.asLong,
                        json.get("refreshToken")?.asString?.let(RepositoryAccessCredential::githubToken), json.get("refreshExpiresAt")?.asLong)
                }
            } catch (e: Exception) {
                if (isPermanentVaultFailure(e)) {
                    recordEvent("cleared:${e.javaClass.simpleName}")
                    store.clear()
                    return null
                }
                if (++attempt >= READ_ATTEMPTS) {
                    recordEvent("unreadable:${e.javaClass.simpleName}")
                    return null
                }
                Thread.sleep(READ_RETRY_MILLIS)
            }
        }
    }

    override fun recordEvent(event: String) {
        Log.w("GitHubAccountVault", event)
        diag.edit().putString("last_event", "$event@${System.currentTimeMillis()}").apply()
    }
    override fun write(account: GitHubStoredAccount) {
        val json = JsonObject().apply {
            addProperty("id", account.account.id); addProperty("login", account.account.login)
            account.credential.withSecret { addProperty("token", it) }
            account.expiresAt?.let { addProperty("expiresAt", it) }
            account.refreshToken?.withSecret { addProperty("refreshToken", it) }
            account.refreshExpiresAt?.let { addProperty("refreshExpiresAt", it) }
        }
        store.write(json.toString())
    }
    override fun clear() = store.clear()
}
