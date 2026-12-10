package com.twkevinzhang.newshub.ai

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.twkevinzhang.newshub.security.EncryptedJsonStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** AI 服務設定，僅以 Android Keystore 加密保存；讀不出來即視為未設定。 */
@Singleton
class AiConfigStore internal constructor(
    read: () -> String?,
    private val write: (String) -> Unit,
    private val erase: () -> Unit,
) {
    private constructor(store: EncryptedJsonStore) : this(store::read, store::write, store::clear)

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        EncryptedJsonStore(context, "ai_config", "newshub_ai_config", "AI config"),
    )

    private val state = MutableStateFlow(runCatching { read()?.let(::decode)?.validated() }.getOrNull())
    val config: StateFlow<AiConfig?> = state.asStateFlow()

    /** 設定無效或寫入失敗時回傳 false，原設定不變。 */
    fun save(c: AiConfig): Boolean {
        val valid = c.validated() ?: return false
        if (runCatching { write(encode(valid)) }.isFailure) return false
        state.value = valid
        return true
    }

    fun clear() {
        erase()
        state.value = null
    }

    // Explicit field names: R8 may rename properties, so no Gson reflection mapping.
    private fun encode(config: AiConfig): String = JsonObject().apply {
        addProperty("baseUrl", config.baseUrl)
        addProperty("token", config.token)
        addProperty("model", config.model)
        addProperty("cfClientId", config.cfClientId)
        addProperty("cfClientSecret", config.cfClientSecret)
    }.toString()

    private fun decode(json: String): AiConfig {
        val value = JsonParser.parseString(json).asJsonObject
        fun field(name: String) = value.get(name).asString
        return AiConfig(
            field("baseUrl"),
            field("token"),
            field("model"),
            field("cfClientId"),
            field("cfClientSecret"),
        )
    }
}
