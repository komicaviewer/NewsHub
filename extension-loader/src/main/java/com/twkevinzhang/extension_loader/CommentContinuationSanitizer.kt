package com.twkevinzhang.extension_loader

import com.twkevinzhang.extension_api.model.Comment
import com.twkevinzhang.extension_api.model.CommentContinuation
import com.twkevinzhang.extension_api.model.CommentSide

/**
 * Gson builds continuations without running Kotlin defaults or `init` checks, so a Source can hand
 * the Host a null side, a blank anchor or an invalid token. Rebuilds each one through its
 * constructor, filling omitted fields with their defaults and dropping the ones it rejects.
 */
internal fun List<CommentContinuation>?.sanitized(): List<CommentContinuation> =
    orEmpty().mapNotNull { raw: CommentContinuation? ->
        raw ?: return@mapNotNull null
        runCatching {
            CommentContinuation(
                token = raw.token,
                parentId = raw.parentId,
                remainingCount = raw.remainingCount,
                anchorCommentId = raw.anchorCommentId?.takeIf { it.isNotBlank() },
                side = (raw.side as CommentSide?) ?: CommentSide.AFTER,
            )
        }.getOrNull()
    }

/** Gson leaves a missing list null and keeps null entries; drops those and comments without an id. */
internal fun List<Comment>?.sanitizedComments(): List<Comment> =
    orEmpty().filter { comment: Comment? -> comment != null && (comment.id as String?) != null }
