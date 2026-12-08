package com.twkevinzhang.newshub.ui.thread

import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.extension_api.model.plainText

/** An original-poster post long enough to be read as an instalment rather than a remark. */
internal const val NOVEL_CHAPTER_MIN_CHARS = 1500

private const val TITLE_MAX_CHARS = 30

/** Blocks searched for a heading, so a chapter that opens with an illustration still has one. */
private const val TITLE_SEARCH_BLOCKS = 3
private val ChapterHeading = Regex(
    "^(第\\s*[0-9０-９一二三四五六七八九十百千零〇两兩]+\\s*[章节節回卷话話篇部集幕]|" +
        "[#＃]\\s*[0-9０-９]+|[0-9０-９]+[、.．]?$|[（(]?[一二三四五六七八九十百]+[)）]?$|" +
        "序章|终章|終章|尾声|尾聲|楔子|番外|后记|後記)",
)
private const val TextIndentSpace = '　'

internal sealed interface NovelBlock {
    data class Prose(val text: String) : NovelBlock

    /** A non-text paragraph kept as the source sent it; [mediaIndex] matches the post gallery. */
    data class Embedded(val paragraph: Paragraph, val mediaIndex: Int?) : NovelBlock
}

internal sealed interface NovelSection {
    val post: Post
    val blocks: List<NovelBlock>

    /** Replies by other people that were posted between this section and the next one. */
    val skippedReplies: Int

    data class Chapter(
        override val post: Post,
        override val blocks: List<NovelBlock>,
        override val skippedReplies: Int,
        val title: String,
        val charCount: Int,
    ) : NovelSection

    /** A short post by the original poster, such as an update notice. */
    data class Note(
        override val post: Post,
        override val blocks: List<NovelBlock>,
        override val skippedReplies: Int,
    ) : NovelSection
}

internal data class NovelReading(
    val sections: List<NovelSection>,
    val otherReplies: List<Post>,
) {
    val chapters: List<NovelSection.Chapter> get() = sections.filterIsInstance<NovelSection.Chapter>()
}

/**
 * Serialised fiction on forums is posted by the original poster across many replies, with short
 * replies by readers in between. Reorders a loaded thread into the poster's sections followed by
 * everyone else's replies.
 */
internal fun buildNovelReading(posts: List<Post>): NovelReading {
    val op = posts.firstOrNull() ?: return NovelReading(emptyList(), emptyList())
    val opAuthor = op.author?.takeIf(String::isNotBlank)
    val isByOp: (Post) -> Boolean = { it === op || (opAuthor != null && it.author == opAuthor) }

    val opPosts = mutableListOf<Pair<Post, Int>>()
    val others = mutableListOf<Post>()
    var skipped = 0
    posts.forEach { post ->
        if (isByOp(post)) {
            if (opPosts.isNotEmpty()) opPosts[opPosts.lastIndex] = opPosts.last().first to skipped
            opPosts += post to 0
            skipped = 0
        } else {
            others += post
            skipped++
        }
    }
    if (opPosts.isNotEmpty()) opPosts[opPosts.lastIndex] = opPosts.last().first to skipped

    val parsed = opPosts.map { (post, skippedAfter) -> Triple(post, novelBlocks(post.content), skippedAfter) }
    val anyLong = parsed.any { (_, blocks, _) -> blocks.proseLength() >= NOVEL_CHAPTER_MIN_CHARS }
    var number = 0
    val sections = parsed.map { (post, blocks, skippedAfter) ->
        val length = blocks.proseLength()
        if (anyLong && length < NOVEL_CHAPTER_MIN_CHARS) {
            NovelSection.Note(post, blocks, skippedAfter)
        } else {
            number++
            val headingIndex = blocks.take(TITLE_SEARCH_BLOCKS).indexOfFirst {
                it is NovelBlock.Prose && it.text.looksLikeHeading()
            }.takeIf { it >= 0 && blocks.size > 1 }
            val title = headingIndex?.let { (blocks[it] as NovelBlock.Prose).text }
            NovelSection.Chapter(
                post = post,
                blocks = if (headingIndex != null) blocks.filterIndexed { i, _ -> i != headingIndex } else blocks,
                skippedReplies = skippedAfter,
                title = title ?: "第 $number 篇",
                charCount = length,
            )
        }
    }
    return NovelReading(sections, others)
}

/**
 * Extensions split a paragraph wherever the markup changes and mark line breaks with blank text,
 * so adjacent text runs are joined and blank markers or newlines end a paragraph.
 */
internal fun novelBlocks(paragraphs: List<Paragraph>): List<NovelBlock> {
    val blocks = mutableListOf<NovelBlock>()
    val buffer = StringBuilder()
    var mediaIndex = 0
    fun flush() {
        buffer.split('\n').forEach { line ->
            val text = line.trim { it.isWhitespace() || it == TextIndentSpace }
            if (text.isNotEmpty()) blocks += NovelBlock.Prose(text)
        }
        buffer.clear()
    }
    paragraphs.forEach { paragraph ->
        when (paragraph) {
            is Paragraph.Text -> if (paragraph.content.isBlank()) flush() else buffer.append(paragraph.content)
            is Paragraph.RichText -> buffer.append(paragraph.plainText())
            is Paragraph.ImageInfo, is Paragraph.VideoInfo -> {
                flush()
                blocks += NovelBlock.Embedded(paragraph, mediaIndex++)
            }
            else -> {
                flush()
                blocks += NovelBlock.Embedded(paragraph, null)
            }
        }
    }
    flush()
    return blocks
}

private fun List<NovelBlock>.proseLength(): Int =
    sumOf { block -> (block as? NovelBlock.Prose)?.text?.count { !it.isWhitespace() } ?: 0 }

private fun String.looksLikeHeading(): Boolean = length <= TITLE_MAX_CHARS && ChapterHeading.containsMatchIn(this)
