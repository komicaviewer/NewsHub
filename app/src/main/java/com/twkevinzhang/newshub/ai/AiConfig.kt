package com.twkevinzhang.newshub.ai

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class AiConfig(
    val baseUrl: String,
    val token: String,
    val model: String,
    val cfClientId: String = "",
    val cfClientSecret: String = "",
) {
    /** Keeps secrets out of logs and crash reports. */
    override fun toString() = "AiConfig(baseUrl=$baseUrl, model=$model)"
}

/** 正規化後回傳；缺必填、非 https、CF 兩欄只填一欄 → null */
fun AiConfig.validated(): AiConfig? {
    val normalized = AiConfig(
        baseUrl = baseUrl.trim().trimEnd('/').removeSuffix("/v1").trimEnd('/'),
        token = token.trim(),
        model = model.trim(),
        cfClientId = cfClientId.trim(),
        cfClientSecret = cfClientSecret.trim(),
    )
    val url = normalized.baseUrl.toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.query != null || url.fragment != null) return null
    // Credentials in the URL would end up wherever the base URL is shown.
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    if (normalized.token.isEmpty() || normalized.model.isEmpty()) return null
    if (normalized.cfClientId.isEmpty() != normalized.cfClientSecret.isEmpty()) return null
    // OkHttp rejects other characters in header values, and its exception can quote the value.
    val headers = listOf(normalized.token, normalized.cfClientId, normalized.cfClientSecret)
    if (headers.any { value -> value.any { it !in ' '..'~' } }) return null
    return normalized
}
