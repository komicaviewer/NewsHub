package com.twkevinzhang.newshub.ui.collection

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import com.twkevinzhang.data.domain.BoardSubscriptionRecord
import com.twkevinzhang.extension_api.model.ThreadSummaryPage

internal data class TimelinePageKey(
    val sourceKey: String,
    /** Summaries hold Host resource handles that die with the source session. */
    val sessionEpoch: String,
    val boardUrl: String,
    val filters: Map<String, String>,
    val pageToken: String?,
    val pageSize: Int,
)

/** Process-lifetime board pages shared by every timeline, until the user pulls to refresh. */
@Singleton
class TimelinePageCache @Inject constructor() {
    private val pages = ConcurrentHashMap<TimelinePageKey, ThreadSummaryPage>()

    internal operator fun get(key: TimelinePageKey): ThreadSummaryPage? = pages[key]

    internal operator fun set(key: TimelinePageKey, page: ThreadSummaryPage) {
        pages[key] = page
    }

    fun invalidate(subscriptions: List<BoardSubscriptionRecord>) {
        val boards = subscriptions.mapTo(hashSetOf()) {
            it.subscription.sourceKey to it.subscription.boardUrl
        }
        pages.keys.removeAll { (it.sourceKey to it.boardUrl) in boards }
    }
}
