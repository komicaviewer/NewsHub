package com.twkevinzhang.newshub.ui.thread

import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.data.SourceAiPreference
import com.twkevinzhang.newshub.data.TranslationDisplay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
    private var saveFails = false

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
        translate = { texts ->
            calls += texts
            gate?.await()
            failure?.let { throw it }
            texts.associateWith { "譯$it" }
        },
    ).also { runCurrent() }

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
}
