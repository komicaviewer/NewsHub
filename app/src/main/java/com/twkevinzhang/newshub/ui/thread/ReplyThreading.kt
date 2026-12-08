package com.twkevinzhang.newshub.ui.thread

import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.newshub.replyTo

internal data class ThreadedPost(
    val post: Post,
    /** The complete tree depth, retained for labels and accessibility. */
    val actualDepth: Int,
    /** The depth used by the layout. Keeping it capped prevents a narrow unreadable column. */
    val visualDepth: Int,
    val parentId: String?,
    /**
     * Visual depth of the post that follows in the list, or 0 for the last one. A guide of an
     * ancestor at depth k continues below this post only while the next post is deeper than k.
     */
    val nextVisualDepth: Int = 0,
)

/**
 * Converts a chronological post list into a stable depth-first reply tree.
 *
 * The first post is the original post and the only root. A post may quote more than one target;
 * the first target that exists in the current thread is treated as its parent. Posts that quote
 * nothing in the thread are replies to the original post, so they share its branch with the
 * direct quotes, and siblings are ordered by time. Cycles are attached to the original post so
 * malformed extension data never hides a post. Visual indentation is capped while the
 * depth-first ordering is preserved.
 */
internal fun List<Post>.asThreadedPosts(maxDepth: Int = 3): List<ThreadedPost> {
    if (isEmpty()) return emptyList()
    val visualDepthLimit = maxDepth.coerceIn(0, 3)

    val originalPost = first()
    val postsById = associateBy(Post::id)
    val parentByPostId = associate { post ->
        post.id to if (post.id == originalPost.id) {
            null
        } else {
            post.replyTo().firstOrNull { targetId ->
                targetId != post.id && targetId in postsById
            } ?: originalPost.id
        }
    }
    val childrenByParent = buildMap<String, MutableList<Post>> {
        this@asThreadedPosts.forEach { post ->
            parentByPostId[post.id]?.let { parentId ->
                getOrPut(parentId) { mutableListOf() }.add(post)
            }
        }
    }.mapValues { (_, children) -> children.inTimeOrder() }
    val result = mutableListOf<ThreadedPost>()
    val visited = mutableSetOf<String>()

    fun append(post: Post, depth: Int, parentId: String?) {
        if (!visited.add(post.id)) return
        result += ThreadedPost(
            post = post,
            actualDepth = depth,
            visualDepth = depth.coerceAtMost(visualDepthLimit),
            parentId = parentId,
        )
        childrenByParent[post.id].orEmpty().forEach { child -> append(child, depth + 1, post.id) }
    }

    append(originalPost, 0, null)
    // Cycles are unreachable from the original post. Attach them to it instead of dropping them.
    forEach { post -> append(post, 1, originalPost.id) }
    return result.mapIndexed { index, item ->
        item.copy(nextVisualDepth = result.getOrNull(index + 1)?.visualDepth ?: 0)
    }
}

/** Sorts by creation time when every post has one; otherwise the source order is kept. */
private fun List<Post>.inTimeOrder(): List<Post> =
    if (all { it.createdAt != null }) sortedBy { it.createdAt } else this

internal fun visibleFraction(
    itemOffset: Int,
    itemSize: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
): Float {
    if (itemSize <= 0) return 0f
    val visibleStart = maxOf(itemOffset, viewportStartOffset)
    val visibleEnd = minOf(itemOffset + itemSize, viewportEndOffset)
    val viewportSize = (viewportEndOffset - viewportStartOffset).coerceAtLeast(1)
    // A media-heavy post may be taller than the viewport and can never be 50% visible relative to
    // its full height. In that case, measure against the viewport so dwelling on its visible area
    // still counts as reading it.
    val visibilityTargetSize = minOf(itemSize, viewportSize)
    return ((visibleEnd - visibleStart).coerceAtLeast(0)).toFloat() / visibilityTargetSize
}
