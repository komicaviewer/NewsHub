package com.twkevinzhang.newshub.ui.thread

import com.twkevinzhang.data.AiSummary
import com.twkevinzhang.extension_api.model.Comment
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.data.SourceAiPreference
import com.twkevinzhang.newshub.data.TranslationDisplay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadAiViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val config = MutableStateFlow<AiConfig?>(AiConfig("https://a.test", "t", "m"))
    private val preferences = MutableStateFlow(mapOf("s" to SourceAiPreference(translateList = true)))
    private val stored = MutableStateFlow<Boolean?>(null)
    private val calls = mutableListOf<List<String>>()
    private var failure: Exception? = null
    private var gate: CompletableDeferred<Unit>? = null
    private var partial = emptyMap<String, String>()
    private var cancelled = 0
    private var saveFails = false
    private val cachedSummary = MutableStateFlow<AiSummary?>(null)
    private var summaryFlow: kotlinx.coroutines.flow.Flow<AiSummary?> = cachedSummary
    private val summarizeCalls = mutableListOf<List<Post>>()
    private var summaryFailure: Exception? = null
    private var summaryGate: CompletableDeferred<Unit>? = null

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = ThreadAiViewModel(
        sourceId = "s",
        config = config,
        preferences = preferences,
        threadToggle = stored,
        saveThreadToggle = { enabled ->
            if (saveFails) throw IllegalStateException("FOREIGN KEY constraint failed")
            stored.value = enabled
        },
        translate = { texts, onPartial ->
            calls += texts
            if (partial.isNotEmpty()) onPartial(partial)
            try {
                gate?.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled++
                throw e
            }
            failure?.let { throw it }
            texts.associateWith { if (it == "same") " same " else "譯$it" }
        },
        cachedSummary = summaryFlow,
        requestSummary = { posts ->
            summarizeCalls += posts
            summaryGate?.await()
            summaryFailure?.let { throw it }
            cachedSummary.value = AiSummary("新總結", summaryReplyCountForTest(posts), 2L)
        },
    ).also { runCurrent() }

    private fun summaryReplyCountForTest(posts: List<Post>) =
        com.twkevinzhang.newshub.ai.summaryReplyCount(posts)

    /** [replies] replies after the first post. */
    private fun thread(replies: Int, commentsOnFirst: Int = 0) = (0..replies).map { i ->
        Post(
            id = "$i",
            author = null,
            createdAt = null,
            thumbnail = null,
            content = listOf(Paragraph.Text("p$i")),
            comments = if (i == 0) List(commentsOnFirst) { Comment("c$it", null, null, listOf(Paragraph.Text("c"))) } else emptyList(),
        )
    }

    private val post = listOf(
        Paragraph.Text("a"),
        Paragraph.Text("b"),
        Paragraph.ImageInfo(raw = "https://x/i.png"),
        Paragraph.Quote("q"),
    )

    @Test
    fun defaultOn_whenSourceTranslatesList() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertTrue(viewModel.translateOn.value)

        preferences.value = mapOf("s" to SourceAiPreference(translateList = false))
        runCurrent()
        assertFalse(viewModel.translateOn.value)
    }

    @Test
    fun explicitOff_wins() = runTest(dispatcher) {
        stored.value = false
        val viewModel = viewModel()
        assertFalse(viewModel.translateOn.value)

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(true, stored.value)
        assertTrue(viewModel.translateOn.value)

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(false, stored.value)
        assertFalse(viewModel.translateOn.value)
    }

    @Test
    fun toggle_storageFailure_doesNotCrashAndStillApplies() = runTest(dispatcher) {
        saveFails = true
        val viewModel = viewModel()

        viewModel.toggle()
        advanceUntilIdle()

        assertFalse(viewModel.translateOn.value)
    }

    @Test
    fun disabled_translationNull() = runTest(dispatcher) {
        config.value = null
        val viewModel = viewModel()

        viewModel.onVisible("t", listOf(post))
        advanceUntilIdle()

        assertFalse(viewModel.aiEnabled.value)
        assertNull(viewModel.translation.value)
        assertNull(viewModel.title.value)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun onVisible_translatesBlocksAndTitle() = runTest(dispatcher) {
        preferences.value = mapOf("s" to SourceAiPreference(translateList = true, display = TranslationDisplay.BILINGUAL))
        val viewModel = viewModel()

        viewModel.onVisible(" t ", listOf(post))
        viewModel.onVisible(" t ", listOf(post, listOf(Paragraph.Text("c"))))
        advanceUntilIdle()

        assertEquals(listOf(listOf("t", "a\nb", "q", "c")), calls)
        assertEquals("譯t", viewModel.title.value)
        assertEquals(
            PostTranslation(
                mapOf("t" to "譯t", "a\nb" to "譯a\nb", "q" to "譯q", "c" to "譯c"),
                TranslationDisplay.BILINGUAL,
            ),
            viewModel.translation.value,
        )

        viewModel.onVisible(" t ", listOf(post))
        advanceUntilIdle()
        assertEquals(1, calls.size)
    }

    @Test
    fun off_noCallsAndNullTranslation_thenOnTranslatesLastVisible() = runTest(dispatcher) {
        stored.value = false
        val viewModel = viewModel()

        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        assertNull(viewModel.translation.value)

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(listOf(listOf("a\nb", "q")), calls)
        assertEquals("譯q", viewModel.translation.value?.byText?.get("q"))
    }

    @Test
    fun failure_noAutoRetry_untilRetry() = runTest(dispatcher) {
        failure = AiError.Auth
        val viewModel = viewModel()

        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()
        assertEquals(AiError.Auth, viewModel.error.value)

        viewModel.onVisible(null, listOf(post, listOf(Paragraph.Text("c"))))
        advanceUntilIdle()
        assertEquals(1, calls.size)

        failure = null
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.error.value)
        assertEquals(listOf("a\nb", "q", "c"), calls.last())
        assertEquals("譯c", viewModel.translation.value?.byText?.get("c"))
    }

    @Test
    fun configChange_clearsAndRetranslatesVisible() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()

        config.value = AiConfig("https://b.test", "t", "m")
        advanceUntilIdle()

        assertEquals(2, calls.size)
        assertEquals("譯q", viewModel.translation.value?.byText?.get("q"))

        config.value = null
        advanceUntilIdle()
        assertNull(viewModel.translation.value)
        assertEquals(2, calls.size)
    }

    @Test
    fun failureAfterTurnedOff_ignored_andTurnOffStaysOff() = runTest(dispatcher) {
        val viewModel = viewModel()
        gate = CompletableDeferred()
        failure = AiError.Network
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()
        assertEquals(1, calls.size)

        viewModel.toggle()
        gate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.translateOn.value)
        assertNull(viewModel.error.value)

        viewModel.turnOff()
        advanceUntilIdle()
        assertFalse(viewModel.translateOn.value)
        assertEquals(false, stored.value)
    }

    @Test
    fun turnOff_withError_clearsErrorAndTurnsOff() = runTest(dispatcher) {
        failure = AiError.Auth
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()
        assertEquals(AiError.Auth, viewModel.error.value)

        viewModel.turnOff()
        advanceUntilIdle()
        assertNull(viewModel.error.value)
        assertFalse(viewModel.translateOn.value)
    }

    @Test
    fun nonAiError_becomesErrorWithoutCrash() = runTest(dispatcher) {
        failure = IllegalStateException("boom")
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()

        assertEquals(AiError.BadResponse, viewModel.error.value)
    }

    @Test
    fun overlay_notReplayedAndNothingSentWhileOff() = runTest(dispatcher) {
        stored.value = false
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        viewModel.onOverlayVisible(listOf(listOf(Paragraph.Text("dialog"))))
        advanceUntilIdle()
        assertTrue(calls.isEmpty())

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(listOf(listOf("a\nb", "q")), calls)

        viewModel.onOverlayVisible(listOf(listOf(Paragraph.Text("dialog"))))
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()
        assertEquals(listOf("dialog"), calls.last())
        assertEquals("譯dialog", viewModel.translation.value?.byText?.get("dialog"))
    }

    @Test
    fun hiddenAt50_offerAt51() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(SummaryUi.Hidden, viewModel.summary.value)

        viewModel.onPostsLoaded(thread(replies = 40, commentsOnFirst = 10))
        runCurrent()
        assertEquals(SummaryUi.Hidden, viewModel.summary.value)

        viewModel.onPostsLoaded(thread(replies = 40, commentsOnFirst = 11))
        runCurrent()
        assertEquals(SummaryUi.Offer, viewModel.summary.value)
        assertTrue(summarizeCalls.isEmpty())
    }

    @Test
    fun disabled_hidden() = runTest(dispatcher) {
        config.value = null
        cachedSummary.value = AiSummary("舊總結", 60, 1L)
        val viewModel = viewModel()
        viewModel.onPostsLoaded(thread(replies = 80))
        runCurrent()
        assertEquals(SummaryUi.Hidden, viewModel.summary.value)

        viewModel.summarize()
        advanceUntilIdle()
        assertTrue(summarizeCalls.isEmpty())
    }

    @Test
    fun cachedSummary_ready() = runTest(dispatcher) {
        cachedSummary.value = AiSummary("舊總結", 60, 1L)
        val viewModel = viewModel()
        viewModel.onPostsLoaded(thread(replies = 60))
        runCurrent()

        assertEquals(SummaryUi.Ready("舊總結", 60, stale = false), viewModel.summary.value)
        viewModel.summarize()
        advanceUntilIdle()
        assertTrue(summarizeCalls.isEmpty())
    }

    @Test
    fun moreReplies_stale() = runTest(dispatcher) {
        cachedSummary.value = AiSummary("舊總結", 60, 1L)
        val viewModel = viewModel()
        viewModel.onPostsLoaded(thread(replies = 70))
        runCurrent()
        assertEquals(SummaryUi.Ready("舊總結", 60, stale = true), viewModel.summary.value)

        summaryGate = CompletableDeferred()
        viewModel.summarize()
        viewModel.summarize()
        runCurrent()
        assertEquals(SummaryUi.Loading, viewModel.summary.value)

        summaryGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, summarizeCalls.size)
        assertEquals(SummaryUi.Ready("新總結", 70, stale = false), viewModel.summary.value)
    }

    @Test
    fun summaryFailure_thenRetry() = runTest(dispatcher) {
        summaryFailure = AiError.Auth
        val viewModel = viewModel()
        viewModel.onPostsLoaded(thread(replies = 51))
        runCurrent()

        viewModel.summarize()
        advanceUntilIdle()
        assertEquals(SummaryUi.Failed(AiError.Auth), viewModel.summary.value)

        summaryFailure = null
        viewModel.summarize()
        advanceUntilIdle()
        assertEquals(2, summarizeCalls.size)
        assertEquals(SummaryUi.Ready("新總結", 51, stale = false), viewModel.summary.value)
    }

    @Test
    fun cachedSummaryReadFailure_doesNotCrash() = runTest(dispatcher) {
        summaryFlow = flow { throw IllegalStateException("no such table") }
        val viewModel = viewModel()
        viewModel.onPostsLoaded(thread(replies = 51))
        runCurrent()

        assertEquals(SummaryUi.Offer, viewModel.summary.value)
    }

    @Test
    fun configCleared_hidesAndDropsFailure() = runTest(dispatcher) {
        summaryFailure = AiError.Network
        val viewModel = viewModel()
        viewModel.onPostsLoaded(thread(replies = 51))
        viewModel.summarize()
        advanceUntilIdle()
        assertEquals(SummaryUi.Failed(AiError.Network), viewModel.summary.value)

        config.value = null
        advanceUntilIdle()
        assertEquals(SummaryUi.Hidden, viewModel.summary.value)

        config.value = AiConfig("https://b.test", "t", "m")
        advanceUntilIdle()
        assertEquals(SummaryUi.Offer, viewModel.summary.value)
    }

    @Test
    fun translating_trueOnlyWhileARequestIsInFlight() = runTest(dispatcher) {
        gate = CompletableDeferred()
        val viewModel = viewModel()
        assertFalse(viewModel.translating.value)

        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()
        assertTrue(viewModel.translating.value)

        gate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.translating.value)
    }

    @Test
    fun translating_falseAfterTurnOffAndConfigChange() = runTest(dispatcher) {
        gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()

        viewModel.turnOff()
        runCurrent()
        assertFalse(viewModel.translating.value)

        config.value = AiConfig("https://b.test", "t", "m")
        viewModel.toggle()
        advanceUntilIdle()
        gate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.translating.value)
    }

    @Test
    fun translationSameAsOriginal_isNotShown() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onVisible("same", listOf(listOf(Paragraph.Text("a"))))
        advanceUntilIdle()

        assertEquals(mapOf("a" to "譯a"), viewModel.translation.value?.byText)
        assertNull(viewModel.title.value)
    }

    @Test
    fun onPostsLoaded_translatesEveryLoadedPostAndComment_visibleFirst() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onPostsLoaded(thread(replies = 2, commentsOnFirst = 1))
        viewModel.onVisible("t", listOf(listOf(Paragraph.Text("p2"))))
        advanceUntilIdle()

        assertEquals(listOf(listOf("t", "p2", "p0", "c", "p1")), calls)

        viewModel.onPostsLoaded(thread(replies = 3, commentsOnFirst = 1))
        advanceUntilIdle()
        assertEquals(listOf("p3"), calls.last())
    }

    @Test
    fun onPostsLoaded_whileOff_sendsNothingUntilTurnedOn() = runTest(dispatcher) {
        stored.value = false
        val viewModel = viewModel()

        viewModel.onPostsLoaded(thread(replies = 1))
        advanceUntilIdle()
        assertTrue(calls.isEmpty())

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(listOf(listOf("p0", "p1")), calls)
    }

    @Test
    fun paused_sendsNothingUntilResumed() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.setPaused(true)
        viewModel.onPostsLoaded(thread(replies = 1))
        advanceUntilIdle()
        assertTrue(calls.isEmpty())

        viewModel.setPaused(false)
        advanceUntilIdle()
        assertEquals(listOf(listOf("p0", "p1")), calls)
    }

    @Test
    fun partialResults_showBeforeTheCallEnds_andSurviveItsFailure() = runTest(dispatcher) {
        gate = CompletableDeferred()
        partial = mapOf("p0" to "譯p0")
        failure = AiError.Http(500)
        val viewModel = viewModel()

        viewModel.onPostsLoaded(thread(replies = 1))
        advanceUntilIdle()
        assertEquals(partial, viewModel.translation.value?.byText)

        gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(AiError.Http(500), viewModel.error.value)
        failure = null
        partial = emptyMap()
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("p1"), calls.last())
    }

    @Test
    fun turnOff_cancelsTheRunningTranslation_andOnAsksAgainForTheRest() = runTest(dispatcher) {
        gate = CompletableDeferred()
        partial = mapOf("q" to "譯q")
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()

        viewModel.turnOff()
        advanceUntilIdle()
        assertEquals(1, cancelled)

        gate = null
        partial = emptyMap()
        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(listOf("a\nb"), calls.last())
        assertEquals("譯q", viewModel.translation.value?.byText?.get("q"))
    }

    @Test
    fun pausing_cancelsTheRunningTranslation() = runTest(dispatcher) {
        gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.onVisible(null, listOf(post))
        advanceUntilIdle()

        viewModel.setPaused(true)
        advanceUntilIdle()

        assertEquals(1, cancelled)
        assertFalse(viewModel.translating.value)
    }
}
