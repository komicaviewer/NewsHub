package com.twkevinzhang.extension_api.model

data class Post(
    val id: String,
    val author: String?,
    val createdAt: Long?,
    val thumbnail: String?,
    val content: List<Paragraph>,
    val comments: List<Comment>,
    val rawHtml: String? = null,
    val sourceIconUrl: String? = null,
    val replyCount: Int? = null,
    /**
     * Source-issued expansion points for comments the first response did not contain. The Host
     * shows every comment in [comments] at once and loads these only on request. Nullable because
     * Gson leaves absent wire fields null even when a default exists.
     */
    val commentContinuations: List<CommentContinuation>? = null,
)
