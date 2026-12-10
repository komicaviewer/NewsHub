package com.twkevinzhang.newshub.ui.collection

import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.ThreadSummary
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.data.SourceAiPreference
import com.twkevinzhang.newshub.data.TranslationDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimelineTranslationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val config = MutableStateFlow<AiConfig?>(AiConfig("https://a.test", "t", "m"))
    private val preferences = MutableStateFlow(mapOf("s" to SourceAiPreference(translateList = true)))
    private val calls = mutableListOf<Pair<String, List<String>>>()
    private var failure: AiError? = null
    private val storedToggle = MutableStateFlow<Boolean?>(null)
    private val savedToggles = mutableListOf<Boolean>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.create(
        preferences: Flow<Map<String, SourceAiPreference>?> = this@TimelineTranslationViewModelTest.preferences,
        translate: suspend (String, List<String>, (Map<String, String>) -> Unit) -> Map<String, String>,
    ) = TimelineTranslationViewModel(config, preferences, storedToggle, { savedToggles += it }, translate)

    private fun TestScope.viewModel() = create { sourceKey, texts, _ ->
        calls += sourceKey to texts
        failure?.let { throw it }
        texts.associateWith { if (it == "same") " same " else "譯$it" }
    }.also { runCurrent() }

    private fun card(id: String, title: String = "title$id", preview: String? = "body$id", sourceId: String = "s") =
        ThreadSummary(
            sourceId = sourceId,
            boardUrl = "https://example.com/board",
            id = id,
            title = title,
            author = null,
            createdAt = null,
            commentCount = null,
            rawImage = null,
            thumbnail = null,
            previewContent = listOfNotNull(preview?.let(Paragraph::Text)),
        )

    @Test
    fun disabledAi_emptyTranslationsAndNoCalls() = runTest(dispatcher) {
        config.value = null
        val viewModel = viewModel()

        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()

        assertTrue(calls.isEmpty())
        assertTrue(viewModel.translations.value.isEmpty())
    }

    @Test
    fun sourceWithoutListTranslate_noCall() = runTest(dispatcher) {
        preferences.value = mapOf("s" to SourceAiPreference(translateList = false))
        val viewModel = viewModel()

        viewModel.onCardVisible("k", card("1"))
        viewModel.onCardVisible("k2", card("2", sourceId = "other"))
        advanceUntilIdle()

        assertTrue(calls.isEmpty())
        assertTrue(viewModel.translations.value.isEmpty())
    }

    @Test
    fun visibleCards_batchedOnce() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onCardVisible("k", card("1"))
        advanceTimeBy(200)
        viewModel.onCardVisible("k", card("2"))
        advanceTimeBy(99)
        runCurrent()
        assertTrue(calls.isEmpty())
        advanceUntilIdle()

        assertEquals(listOf("k" to listOf("title1", "body1", "title2", "body2")), calls)
        assertEquals(
            CardTranslation("譯title1", "譯body1", TranslationDisplay.REPLACE),
            viewModel.translations.value["k" to "1"],
        )

        // Seen again (scrolled back): nothing re-sent.
        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()
        assertEquals(1, calls.size)
    }

    @Test
    fun failure_stopsAutoRetry() = runTest(dispatcher) {
        failure = AiError.Auth
        val viewModel = viewModel()

        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()
        assertEquals(AiError.Auth, viewModel.error.value)

        viewModel.onCardVisible("k", card("1"))
        viewModel.onCardVisible("k", card("2"))
        advanceUntilIdle()
        assertEquals(1, calls.size)

        failure = null
        viewModel.retry()
        advanceUntilIdle()

        assertNull(viewModel.error.value)
        assertEquals(listOf("title1", "body1", "title2", "body2"), calls.last().second)
        assertEquals("譯body2", viewModel.translations.value["k" to "2"]?.preview)
    }

    @Test
    fun unexpectedFailure_showsErrorInsteadOfCrashing() = runTest(dispatcher) {
        val viewModel = create { _, _, _ ->
            throw IllegalStateException("boom")
        }.also { runCurrent() }

        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()

        assertEquals(AiError.BadResponse, viewModel.error.value)
    }

    @Test
    fun listTranslateSwitchedOff_hidesTranslations() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()

        preferences.value = mapOf("s" to SourceAiPreference(translateList = true, TranslationDisplay.BILINGUAL))
        runCurrent()
        assertEquals(TranslationDisplay.BILINGUAL, viewModel.translations.value["k" to "1"]?.display)

        preferences.value = emptyMap()
        runCurrent()
        assertTrue(viewModel.translations.value.isEmpty())
    }

    @Test
    fun configChange_clearsTranslationsAndError() = runTest(dispatcher) {
        failure = AiError.Auth
        val viewModel = viewModel()
        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()

        config.value = AiConfig("https://a.test", "t2", "m")
        runCurrent()
        assertNull(viewModel.error.value)

        failure = null
        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()
        assertEquals(2, calls.size)
        assertEquals("譯title1", viewModel.translations.value["k" to "1"]?.title)

        config.value = null
        runCurrent()
        assertTrue(viewModel.translations.value.isEmpty())
    }

    @Test
    fun cardsReportedBeforePreferencesLoad_areTranslated() = runTest(dispatcher) {
        val loading = MutableStateFlow<Map<String, SourceAiPreference>?>(null)
        val viewModel = create(loading) { sourceKey, texts, _ ->
            calls += sourceKey to texts
            texts.associateWith { if (it == "same") " same " else "譯$it" }
        }
        viewModel.onCardVisible("k", card("1", preview = null))
        advanceUntilIdle()
        assertTrue(calls.isEmpty())

        loading.value = preferences.value
        advanceUntilIdle()
        assertEquals(listOf("k" to listOf("title1")), calls)
        assertEquals(CardTranslation("譯title1", null, TranslationDisplay.REPLACE), viewModel.translations.value["k" to "1"])
    }

    @Test
    fun translationSameAsOriginal_isNotShown() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onCardVisible("k", card("1", title = "same"))
        viewModel.onCardVisible("k", card("2", title = "same", preview = null))
        advanceUntilIdle()

        assertEquals(
            CardTranslation(null, "譯body1", TranslationDisplay.REPLACE),
            viewModel.translations.value["k" to "1"],
        )
        assertNull(viewModel.translations.value["k" to "2"])
    }

    @Test
    fun toggleOff_hidesAndSendsNothing_toggleOnTranslatesSeenCards() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(true, viewModel.translateOn.value)
        viewModel.toggle()
        runCurrent()

        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        assertEquals(false, viewModel.translateOn.value)

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(listOf("k" to listOf("title1", "body1")), calls)
        assertEquals("譯title1", viewModel.translations.value["k" to "1"]?.title)
        assertEquals(listOf(false, true), savedToggles)

        viewModel.toggle()
        runCurrent()
        assertTrue(viewModel.translations.value.isEmpty())
    }

    @Test
    fun storedOff_isNotTranslated() = runTest(dispatcher) {
        storedToggle.value = false
        val viewModel = viewModel()

        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()

        assertTrue(calls.isEmpty())
    }

    @Test
    fun turningOff_cancelsRunningRequest_keepsWhatArrived() = runTest(dispatcher) {
        var cancelled = false
        val viewModel = create { _, texts, onPartial ->
            calls += "k" to texts
            onPartial(mapOf("title1" to "譯title1"))
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        runCurrent()
        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()
        assertTrue(viewModel.translating.value)
        assertEquals("譯title1", viewModel.translations.value["k" to "1"]?.title)

        viewModel.turnOff()
        runCurrent()
        assertTrue(cancelled)
        assertEquals(false, viewModel.translating.value)

        viewModel.toggle()
        advanceUntilIdle()
        assertEquals(listOf("body1"), calls.last().second)
        assertEquals("譯title1", viewModel.translations.value["k" to "1"]?.title)
    }

    @Test
    fun listSources_onlyThoseWithListTranslateAndAi() = runTest(dispatcher) {
        preferences.value = mapOf(
            "s" to SourceAiPreference(translateList = true),
            "t" to SourceAiPreference(translateList = false),
        )
        val viewModel = viewModel()
        assertEquals(setOf("s"), viewModel.listSources.value)

        config.value = null
        runCurrent()
        assertTrue(viewModel.listSources.value.isEmpty())
    }

    @Test
    fun toggleAgain_doesNotResendTextsAlreadyAnsweredWithoutTranslation() = runTest(dispatcher) {
        val viewModel = create { sourceKey, texts, _ ->
            calls += sourceKey to texts
            emptyMap()
        }
        runCurrent()
        viewModel.onCardVisible("k", card("1"))
        advanceUntilIdle()

        viewModel.toggle()
        runCurrent()
        viewModel.toggle()
        advanceUntilIdle()

        assertEquals(1, calls.size)
    }
}
