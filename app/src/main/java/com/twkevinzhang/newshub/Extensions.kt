package com.twkevinzhang.newshub

import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import java.net.URLEncoder

// Navigation decodes arguments with Uri.decode, which leaves '+' as is; URLEncoder emits '+' for spaces.
fun String.encode(): String = URLEncoder.encode(this, "utf-8").replace("+", "%20")

fun List<Post>.filterRepliesBy(threadId: String?): List<Post> {
    return if (threadId == null)
        this.filter { it.replyTo().isEmpty() }
    else
        this.filter { it.replyTo().contains(threadId) }
}

fun Post.replyTo(): List<String> {
    return content
        .filterIsInstance<Paragraph.ReplyTo>()
        .map { paragraph -> paragraph.targetId }
}
