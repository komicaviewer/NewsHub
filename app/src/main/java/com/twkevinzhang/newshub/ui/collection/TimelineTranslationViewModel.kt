package com.twkevinzhang.newshub.ui.collection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.twkevinzhang.extension_api.model.ThreadSummary
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiConfigStore
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.ai.Translator
import com.twkevinzhang.newshub.data.PreferenceStore
import com.twkevinzhang.newshub.data.SourceAiPreference
import com.twkevinzhang.newshub.data.TranslationDisplay
import com.twkevinzhang.newshub.ui.component.cardContent
import com.twkevinzhang.newshub.ui.component.cardPresentation
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.logging.Logger
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

data class CardTranslation(val title: String?, val preview: String?, val display: TranslationDisplay)

private const val BATCH_WINDOW_MILLIS = 300L

/** (sourceKey, original text); the Translator caches per source, so the key does too. */
private typealias TextKey = Pair<String, String>

/** Translates the title and preview of timeline cards whose source has list translation on. */
@HiltViewModel
class TimelineTranslationViewModel internal constructor(
    private val config: StateFlow<AiConfig?>,
    preferences: Flow<Map<String, SourceAiPreference>?>,
    private val translate: suspend (sourceKey: String, texts: List<String>) -> Map<String, String>,
) : ViewModel() {
    @Inject
    constructor(configStore: AiConfigStore, preferenceStore: PreferenceStore, translator: Translator) :
        this(configStore.config, preferenceStore.sourceAiPreferences, translator::translate)

    private class Card(val sourceId: String, val title: String?, val preview: String?)

    /** Null until loaded, so cards seen at startup are not mistaken for untranslated sources. */
    private val preferences = preferences.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val cards = MutableStateFlow<Map<Pair<String, String>, Card>>(emptyMap())
    private val results = MutableStateFlow<Map<TextKey, String>>(emptyMap())
    private val _error = MutableStateFlow<AiError?>(null)
    val error: StateFlow<AiError?> = _error.asStateFlow()

    // Main-thread state; values are the text's sourceId, checked again when the batch is sent.
    private val awaitingPreferences = mutableListOf<Pair<String, ThreadSummary>>()
    private val pending = LinkedHashMap<TextKey, String>()
    private val failed = LinkedHashMap<TextKey, String>()
    private val requested = HashSet<TextKey>()
    private var session = SupervisorJob(viewModelScope.coroutineContext.job)
    private var batchTimer: Job? = null

    val translations: StateFlow<Map<Pair<String, String>, CardTranslation>> =
        combine(config, this.preferences, cards, results) { config, preferences, cards, results ->
            if (config == null || preferences == null) return@combine emptyMap()
            cards.mapNotNull { (key, card) ->
                val preference = preferences[card.sourceId]?.takeIf { it.translateList } ?: return@mapNotNull null
                // Names and the like come back unchanged; showing them again only repeats the line.
                fun translated(original: String?) = original
                    ?.let { results[key.first to it] }
                    ?.takeIf { it.trim() != original.trim() }
                val title = translated(card.title)
                val preview = translated(card.preview)
                if (title == null && preview == null) null else key to CardTranslation(title, preview, preference.display)
            }.toMap()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        // Other credentials or model, or none: earlier results and failures no longer apply.
        viewModelScope.launch { config.drop(1).collect { reset() } }
        viewModelScope.launch {
            this@TimelineTranslationViewModel.preferences.filterNotNull().first()
            awaitingPreferences.toList().also { awaitingPreferences.clear() }
                .forEach { (sourceKey, summary) -> onCardVisible(sourceKey, summary) }
        }
    }

    fun onCardVisible(sourceKey: String, summary: ThreadSummary) {
        if (config.value == null) return
        val preferences = preferences.value ?: run {
            awaitingPreferences += sourceKey to summary
            return
        }
        if (preferences[summary.sourceId]?.translateList != true) return
        val presentation = summary.cardPresentation(summary.cardContent(alwaysUseRawImage = false))
        cards.update {
            it + ((sourceKey to summary.id) to Card(summary.sourceId, presentation.title, presentation.preview))
        }
        listOfNotNull(presentation.title, presentation.preview)
            .map { sourceKey to it }
            .filterNot { it in requested || it in failed }
            .forEach { pending[it] = summary.sourceId }
        scheduleBatch()
    }

    /** Sends the failed texts again, plus those held back while the error was shown. */
    fun retry() {
        if (_error.value == null) return
        _error.value = null
        val again = LinkedHashMap(failed).apply { putAll(pending) }
        failed.clear()
        pending.clear()
        pending.putAll(again)
        batchTimer?.cancel()
        send()
    }

    private fun scheduleBatch() {
        if (pending.isEmpty() || _error.value != null || batchTimer?.isActive == true) return
        batchTimer = viewModelScope.launch(session) {
            delay(BATCH_WINDOW_MILLIS)
            send()
        }
    }

    private fun send() {
        if (_error.value != null) return
        val preferences = preferences.value.orEmpty()
        // A source switched off meanwhile is dropped; seeing its cards again re-queues them.
        val batch = pending.filterValues { preferences[it]?.translateList == true }
        pending.clear()
        requested += batch.keys
        batch.keys.groupBy({ it.first }, { it.second }).forEach { (sourceKey, texts) ->
            viewModelScope.launch(session) {
                try {
                    val translated = translate(sourceKey, texts)
                    results.update { current -> current + translated.mapKeys { (text, _) -> sourceKey to text } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    texts.forEach { text ->
                        val key = sourceKey to text
                        requested -= key
                        failed[key] = batch.getValue(key)
                    }
                    if (_error.value == null) {
                        _error.value = e as? AiError ?: AiError.BadResponse.also {
                            // Class name only: messages can quote forum text.
                            Logger.getLogger("TimelineTranslationViewModel").warning("translate: ${e.javaClass.simpleName}")
                        }
                    }
                }
            }
        }
    }

    private fun reset() {
        session.cancel()
        session = SupervisorJob(viewModelScope.coroutineContext.job)
        batchTimer = null
        pending.clear()
        failed.clear()
        requested.clear()
        cards.value = emptyMap()
        results.value = emptyMap()
        _error.value = null
    }
}
