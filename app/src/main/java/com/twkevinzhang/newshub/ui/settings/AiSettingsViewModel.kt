package com.twkevinzhang.newshub.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.twkevinzhang.data.AiCacheRepository
import com.twkevinzhang.newshub.ai.AiClient
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiConfigStore
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.ai.validated
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class AiSettingsStatus(val label: String, val isError: Boolean = false) {
    Saved("已儲存"),
    Cleared("已清除"),
    Connected("成功"),
    Invalid("欄位有誤", true),
    SaveFailed("儲存失敗", true),
    ClearFailed("清除失敗", true),
    AuthFailed("驗證失敗", true),
    Unreachable("連不上", true),
    RateLimited("請求過多", true),
    ServerError("伺服器錯誤", true),
    BadResponse("回應錯誤", true),
}

/** Field values live only here: secrets must never reach saved instance state. */
@HiltViewModel
class AiSettingsViewModel internal constructor(
    private val store: AiConfigStore,
    private val listModels: suspend (AiConfig) -> List<String>,
    private val cache: AiCacheRepository,
) : ViewModel() {
    @Inject
    constructor(store: AiConfigStore, client: AiClient, cache: AiCacheRepository) :
        this(store, client::listModels, cache)

    var url by mutableStateOf("")
        private set
    var token by mutableStateOf("")
        private set
    var model by mutableStateOf("")
        private set
    var cfClientId by mutableStateOf("")
        private set
    var cfClientSecret by mutableStateOf("")
        private set
    var models by mutableStateOf(emptyList<String>())
        private set
    var testing by mutableStateOf(false)
        private set
    var status by mutableStateOf<AiSettingsStatus?>(null)
        private set

    private var testJob: Job? = null
    /** Bumped by every newer action, so a late cache result is not reported over it. */
    private var action = 0

    init {
        show(store.config.value)
    }

    fun onUrlChange(value: String) = editConnection { url = value }
    fun onTokenChange(value: String) = editConnection { token = value }
    fun onCfClientIdChange(value: String) = editConnection { cfClientId = value }
    fun onCfClientSecretChange(value: String) = editConnection { cfClientSecret = value }

    fun onModelChange(value: String) {
        model = value
        if (!testing) status = null
    }

    fun save() {
        cancelTest()
        if (url.isBlank() && token.isBlank() && model.isBlank()) return clearConfig()
        val config = form().validated()
        status = when {
            config == null -> AiSettingsStatus.Invalid
            store.save(config) -> {
                show(config)
                AiSettingsStatus.Saved
            }
            else -> AiSettingsStatus.SaveFailed
        }
    }

    fun testConnection() {
        cancelTest()
        // Listing models needs no model, but validation does.
        val config = form().let { it.copy(model = it.model.ifBlank { "-" }) }.validated()
        if (config == null) {
            status = AiSettingsStatus.Invalid
            return
        }
        status = null
        testing = true
        testJob = viewModelScope.launch {
            try {
                models = listModels(config)
                status = AiSettingsStatus.Connected
            } catch (error: CancellationException) {
                throw error
            } catch (error: AiError) {
                models = emptyList()
                status = statusOf(error)
            }
            testing = false
        }
    }

    fun cancelTest() {
        action++
        testJob?.cancel()
        testJob = null
        testing = false
    }

    fun clearConfig() {
        cancelTest()
        status = if (runCatching { store.clear() }.isSuccess) {
            show(null)
            models = emptyList()
            AiSettingsStatus.Cleared
        } else {
            AiSettingsStatus.ClearFailed
        }
    }

    fun clearCache() {
        cancelTest()
        status = null
        val current = action
        viewModelScope.launch {
            val result = try {
                cache.clearAll()
                AiSettingsStatus.Cleared
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AiSettingsStatus.ClearFailed
            }
            if (current == action) status = result
        }
    }

    /** A result or model list from other connection settings is no longer true. */
    private fun editConnection(edit: () -> Unit) {
        cancelTest()
        edit()
        models = emptyList()
        status = null
    }

    private fun form() = AiConfig(url, token, model, cfClientId, cfClientSecret)

    private fun show(config: AiConfig?) {
        url = config?.baseUrl.orEmpty()
        token = config?.token.orEmpty()
        model = config?.model.orEmpty()
        cfClientId = config?.cfClientId.orEmpty()
        cfClientSecret = config?.cfClientSecret.orEmpty()
    }

    private fun statusOf(error: AiError) = when (error) {
        AiError.Auth -> AiSettingsStatus.AuthFailed
        AiError.Network -> AiSettingsStatus.Unreachable
        AiError.RateLimited -> AiSettingsStatus.RateLimited
        is AiError.Http -> AiSettingsStatus.ServerError
        AiError.BadResponse -> AiSettingsStatus.BadResponse
        AiError.Storage -> AiSettingsStatus.SaveFailed
    }
}
