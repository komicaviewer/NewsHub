package com.twkevinzhang.newshub.github

import kotlinx.coroutines.delay
import okhttp3.FormBody
import okhttp3.Request
import com.twkevinzhang.marketplace.RepositoryAccessCredential

class GitHubDeviceChallenge internal constructor(internal val deviceCode: String, val userCode: String,
    val verificationUri: String, val expiresAt: Long, internal val intervalSeconds: Long) {
    override fun toString() = "GitHubDeviceChallenge(REDACTED)"
}

class GitHubOAuthToken(val credential: RepositoryAccessCredential, val expiresAt: Long?,
    val refreshToken: RepositoryAccessCredential? = null, val refreshExpiresAt: Long? = null) {
    override fun toString() = "GitHubOAuthToken(REDACTED)"
}

class GitHubOAuthClient(private val http: GitHubHttp, val clientId: String,
    private val now: () -> Long = System::currentTimeMillis) {
    suspend fun start(): GitHubDeviceChallenge {
        check(clientId.isNotBlank()) { "GitHub 登入尚未設定。" }
        val json = post("device/code", FormBody.Builder().add("client_id", clientId).add("scope", "repo").build())
        val uri = json.get("verification_uri")?.asString
        if (uri != "https://github.com/login/device") throw GitHubFailure()
        val expires = json.get("expires_in").asLong.coerceIn(1, 900)
        return GitHubDeviceChallenge(json.get("device_code").asString, json.get("user_code").asString,
            uri, now() + expires * 1000, json.get("interval")?.asLong?.coerceIn(1, 900) ?: 5)
    }

    suspend fun awaitAuthorization(challenge: GitHubDeviceChallenge): GitHubOAuthToken {
        var interval = challenge.intervalSeconds
        while (now() < challenge.expiresAt) {
            val wait = interval * 1000
            if (now() + wait >= challenge.expiresAt) break
            delay(wait)
            // The app is usually in the background here, where a request can fail; keep polling until expiry.
            val json = try {
                post("oauth/access_token", FormBody.Builder().add("client_id", clientId)
                    .add("device_code", challenge.deviceCode).add("grant_type", "urn:ietf:params:oauth:grant-type:device_code").build())
            } catch (e: GitHubFailure) {
                if (e.transient) continue else throw e
            }
            when (json.get("error")?.asString) {
                "authorization_pending" -> Unit
                "slow_down" -> interval = maxOf(interval + 5, json.get("interval")?.asLong ?: 0)
                null -> return parseToken(json)
                else -> throw GitHubFailure(kind = json.get("error").asString)
            }
        }
        throw GitHubFailure(kind = "expired_token")
    }

    /**
     * Exchanges a refresh token for a new pair. A token issued by the device flow needs no client secret.
     * The old refresh token is single-use: the caller must persist the returned pair before anything else.
     */
    suspend fun refresh(refreshToken: RepositoryAccessCredential): GitHubOAuthToken {
        check(clientId.isNotBlank()) { "GitHub 登入尚未設定。" }
        val body = refreshToken.withSecret { secret -> FormBody.Builder().add("client_id", clientId)
            .add("grant_type", "refresh_token").add("refresh_token", secret).build() }
        val json = post("oauth/access_token", body)
        json.get("error")?.asString?.let { throw GitHubFailure(kind = it) }
        return parseToken(json).also { if (it.refreshToken == null) throw GitHubFailure() }
    }

    private fun parseToken(json: com.google.gson.JsonObject): GitHubOAuthToken {
        if (json.get("token_type")?.asString != "bearer" ||
            "repo" !in (json.get("scope")?.asString ?: "").split(',', ' ')) throw GitHubFailure()
        return GitHubOAuthToken(RepositoryAccessCredential.githubToken(json.get("access_token").asString),
            json.get("expires_in")?.asLong?.let { now() + it.coerceIn(1, 86400) * 1000 },
            json.get("refresh_token")?.asString?.let(RepositoryAccessCredential::githubToken),
            json.get("refresh_token_expires_in")?.asLong?.let { now() + it.coerceIn(1, 31_536_000) * 1000 })
    }

    private suspend fun post(path: String, body: FormBody) = http.json(Request.Builder()
        .url("https://github.com/login/$path").header("Accept", "application/json").post(body).build()).first.asJsonObject
}
