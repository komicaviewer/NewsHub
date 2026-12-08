package com.twkevinzhang.extension_api.model

data class Comment(
    val id: String,
    val author: String?,
    val createdAt: Long?,
    val content: List<Paragraph>,
    /** Null for a root comment; otherwise the stable id of its direct parent. */
    val parentId: String? = null,
    /** The commenter's stance toward the post, such as a PTT 推/噓/→; null when the source has none. */
    val reaction: CommentReaction? = null,
)

enum class CommentReaction { UP, DOWN, NEUTRAL }
