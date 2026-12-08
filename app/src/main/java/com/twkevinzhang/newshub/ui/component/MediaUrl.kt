package com.twkevinzhang.newshub.ui.component

/**
 * Keeps only http(s) URLs as image/video models. Persisted `newshub-*` values are dead handles
 * from older versions, and other schemes (file:, content: ...) must not reach Coil's fetchers.
 */
internal fun mediaUrlOrNull(url: String?): String? =
    url?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
