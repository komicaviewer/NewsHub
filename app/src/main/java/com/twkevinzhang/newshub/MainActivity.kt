package com.twkevinzhang.newshub

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.twkevinzhang.extension_api.AuthenticatedSource
import com.twkevinzhang.extension_loader.ExtensionLoader
import com.twkevinzhang.newshub.auth.SourceSessionManager
import com.twkevinzhang.newshub.auth.oauth.OAuth1Completion
import com.twkevinzhang.newshub.auth.oauth.OAuth1Coordinator
import com.twkevinzhang.newshub.auth.oauth.OAuthCompletion
import com.twkevinzhang.newshub.auth.oauth.OAuthCoordinator
import com.twkevinzhang.newshub.ui.bindAppScreen
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var oauthCoordinator: OAuthCoordinator
    @Inject lateinit var oauth1Coordinator: OAuth1Coordinator
    @Inject lateinit var sourceSessionManager: SourceSessionManager
    @Inject lateinit var extensionLoader: ExtensionLoader

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val navController = rememberNavController()
            bindAppScreen(navController = navController)
        }
        handleOAuthCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthCallback(intent)
    }

    private fun handleOAuthCallback(callbackIntent: Intent) {
        if (callbackIntent.action != Intent.ACTION_VIEW) return
        val uri = callbackIntent.data ?: return
        if (!uri.scheme.equals("com.twkevinzhang.newshub.oauth", ignoreCase = true) ||
            !uri.host.equals("callback", ignoreCase = true)
        ) return
        // Do not leave a reusable authorization code in the Activity's retained Intent.
        callbackIntent.data = null
        lifecycleScope.launch {
            if (uri.getQueryParameter("oauth_token") != null || oauth1Coordinator.acceptsRedirect(uri)) {
                handleOAuth1Completion(oauth1Coordinator.handleRedirect(uri))
                return@launch
            }
            when (val result = oauthCoordinator.handleRedirect(uri)) {
                is OAuthCompletion.Success -> {
                    val source = extensionLoader.getSource(result.sourceId) as? AuthenticatedSource
                    val sessionIsValid = runCatching {
                        withContext(Dispatchers.IO) { source?.validateSession() == true }
                    }.getOrDefault(false)
                    if (sessionIsValid) {
                        sourceSessionManager.markSignedIn(result.sourceId)
                    } else {
                        oauthCoordinator.logout(result.identity)
                        sourceSessionManager.markExpired(result.sourceId)
                        Toast.makeText(
                            this@MainActivity,
                            "OAuth 已授權，但來源驗證失敗，請重新登入。",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                is OAuthCompletion.Failure -> {
                    result.sourceId?.let(sourceSessionManager::markExpired)
                    Toast.makeText(this@MainActivity, result.userMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private suspend fun handleOAuth1Completion(result: OAuth1Completion) {
        when (result) {
            is OAuth1Completion.Success -> {
                val source = extensionLoader.getSource(result.sourceId) as? AuthenticatedSource
                val sessionIsValid = runCatching {
                    withContext(Dispatchers.IO) { source?.validateSession() == true }
                }.getOrDefault(false)
                if (sessionIsValid) {
                    sourceSessionManager.markSignedIn(result.sourceId)
                } else {
                    oauth1Coordinator.logout(result.identity)
                    sourceSessionManager.markExpired(result.sourceId)
                    Toast.makeText(
                        this@MainActivity,
                        "OAuth 已授權，但來源驗證失敗，請重新登入。",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            is OAuth1Completion.Failure -> {
                result.sourceId?.let(sourceSessionManager::markExpired)
                Toast.makeText(this@MainActivity, result.userMessage, Toast.LENGTH_LONG).show()
            }
        }
    }
}
