package com.twkevinzhang.extension_api.model

/** A page for the Host's in-app WebView, with the Referer its site requires to serve it. */
data class WebPageRequest(
    val url: String,
    val referer: String? = null,
)
