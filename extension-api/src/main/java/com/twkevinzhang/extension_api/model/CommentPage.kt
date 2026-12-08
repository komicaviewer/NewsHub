package com.twkevinzhang.extension_api.model

data class CommentPage(
    /** Loaded comments in display order, top to bottom. */
    val comments: List<Comment>,
    /** Source-issued expansion points for comments this page did not contain. */
    val continuations: List<CommentContinuation> = emptyList(),
)

/** Which side of the anchor the omitted comments belong on. */
enum class CommentSide { BEFORE, AFTER }

data class CommentContinuation(
    /** Opaque source-defined token. The Host must return it unchanged. */
    val token: String,
    /** Null for more root comments; otherwise the branch to which loaded comments belong. */
    val parentId: String? = null,
    val remainingCount: Int? = null,
    /**
     * A comment on the same level as this continuation. Null means the edge of that level:
     * its first comment for [CommentSide.BEFORE], its last for [CommentSide.AFTER].
     */
    val anchorCommentId: String? = null,
    val side: CommentSide = CommentSide.AFTER,
) {
    init {
        require(token.isNotBlank() && token.length <= MAX_COMMENT_CONTINUATION_LENGTH) {
            "Comment continuation token is invalid"
        }
        require(parentId == null || parentId.isNotBlank()) { "Comment continuation parent id is invalid" }
        require(anchorCommentId == null || anchorCommentId.isNotBlank()) {
            "Comment continuation anchor id is invalid"
        }
        require(remainingCount == null || remainingCount >= 0) {
            "Comment continuation count is invalid"
        }
    }
}

private const val MAX_COMMENT_CONTINUATION_LENGTH = 16 * 1024
