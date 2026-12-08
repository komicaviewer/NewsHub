package com.twkevinzhang.newshub.ui.collection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import com.twkevinzhang.data.domain.BoardSubscriptionEntity
import com.twkevinzhang.data.domain.BoardSubscriptionRecord
import com.twkevinzhang.data.domain.CanonicalSourceIdentities
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.SourceIdentity
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardPage
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.Thread
import com.twkevinzhang.extension_api.model.ThreadSummary

class TimelinePagerInputTest {

    @Test
    fun `source snapshot loading creates a new pager input that resolves the source`() {
        val subscriptions = listOf(subscription("ptt"))
        val source = source("ptt")
        val beforeSourcesLoad = createTimelinePagerInput(
            subscriptions = subscriptions,
            selectedSourceId = null,
            sources = emptyList(),
        )
        val afterSourcesLoad = createTimelinePagerInput(
            subscriptions = subscriptions,
            selectedSourceId = null,
            sources = listOf(source),
        )

        assertNotEquals(beforeSourcesLoad, afterSourcesLoad)
        assertNull(beforeSourcesLoad.resolveSource("ptt"))
        assertSame(source, afterSourcesLoad.resolveSource("ptt"))
    }

    @Test
    fun `pager input applies the selected source filter`() {
        val input = createTimelinePagerInput(
            subscriptions = listOf(subscription("ptt"), subscription("komica")),
            selectedSourceId = "komica",
            sources = listOf(source("ptt"), source("komica")),
        )

        assertEquals(listOf("komica"), input.subscriptions.map { it.sourceIdentity.sourceId })
        assertNull(input.resolveSource("missing"))
    }

    @Test
    fun `pager input retains the effective feed filter selections`() {
        val selections = mapOf(
            "reddit" to mapOf("sort" to "controversial", "time" to "month"),
        )

        val input = createTimelinePagerInput(
            subscriptions = listOf(subscription("reddit")),
            selectedSourceId = "reddit",
            sources = listOf(source("reddit")),
            feedFiltersBySource = selections,
        )

        assertEquals(selections, input.feedFiltersBySource)
    }

    private fun subscription(sourceId: String): BoardSubscriptionRecord {
        val stored = CanonicalSourceIdentities.fromRuntimeIdentity(identity(sourceId))
        return BoardSubscriptionRecord(
            subscription = BoardSubscriptionEntity(
                id = "subscription-$sourceId",
                collectionId = "collection",
                sourceKey = stored.sourceKey,
                boardUrl = "https://example.com/$sourceId",
                boardName = sourceId,
                sortOrder = 0,
            ),
            sourceIdentity = stored,
        )
    }

    private fun source(sourceId: String) = object : Source {
        override val id = sourceId
        override val sourceIdentity = identity(sourceId)
        override val name = sourceId
        override val language = "zh-TW"
        override val version = 1
        override val iconUrl: String? = null
        override val defaultTimelineImage = ImageQuality.THUMBNAIL
        override val defaultDetailImage = ImageQuality.THUMBNAIL
        override val needsLogin = false

        override suspend fun getBoardPage(request: BoardPageRequest) = BoardPage(emptyList())

        override suspend fun getThreadSummaries(board: Board, page: Int): List<ThreadSummary> =
            emptyList()

        override suspend fun getThread(summary: ThreadSummary): Thread = error("Not used")
    }

    private fun identity(sourceId: String) = SourceIdentity(
        packageName = "test.$sourceId",
        signerSha256 = "a".repeat(64),
        sourceId = sourceId,
    )
}
