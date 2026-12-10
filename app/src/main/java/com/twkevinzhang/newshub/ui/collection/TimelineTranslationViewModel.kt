package com.twkevinzhang.newshub.ui.collection

import androidx.lifecycle.SavedStateHandle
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
import kotlinx.coroutines.flow.map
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
    storedToggle: Flow<Boolean?>,
    private val saveToggle: suspend (Boolean) -> Unit,
    private val translate: suspend (
        sourceKey: String,
        texts: List<String>,
        onPartial: (Map<String, String>) -> Unit,
    ) -> Map<String, String>,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        configStore: AiConfigStore,
        preferenceStore: PreferenceStore,
        translator: Translator,
    ) : this(configStore, preferenceStore, translator, checkNotNull(savedStateHandle.get<String>("collectionId")))

    private constructor(
        configStore: AiConfigStore,
        preferenceStore: PreferenceStore,
        translator: Translator,
        collectionId: String,
    ) : this(
        config = configStore.config,
        preferences = preferenceStore.sourceAiPreferences,
        storedToggle = preferenceStore.observeCollectionTranslate(collectionId),
        saveToggle = { preferenceStore.setCollectionTranslate(collectionId, it) },
        translate = translator::translate,
    )

    private class Card(val sourceId: String, val title: String?, val preview: String?)

    /** Null until loaded, so cards seen at startup are not mistaken for untranslated sources. */
    private val preferences = preferences.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** Applies the user's tap at once, and for this visit even if saving it fails. */
    private val sessionToggle = MutableStateFlow<Boolean?>(null)

    /** Null until the stored switch is read, so a collection switched off sends nothing meanwhile. */
    private val toggleState: StateFlow<Boolean?> =
        combine(sessionToggle, storedToggle.map { it ?: true }) { session, stored -> session ?: stored }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val translateOn: StateFlow<Boolean> = toggleState.map { it == true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Sources with list translation, empty without AI; the switch is shown for collections holding one. */
    val listSources: StateFlow<Set<String>> = combine(config, this.preferences) { config, preferences ->
        if (config == null) emptySet() else preferences.orEmpty().filterValues { it.translateList }.keys
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val inFlight = MutableStateFlow(0)
    val translating: StateFlow<Boolean> = combine(translateOn, inFlight) { on, count -> on && count > 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val cards = MutableStateFlow<Map<Pair<String, String>, Card>>(emptyMap())
    private val results = MutableStateFlow<Map<TextKey, String>>(emptyMap())
    private val _error = MutableStateFlow<AiError?>(null)
    val error: StateFlow<AiError?> = _error.asStateFlow()

    // Main-thread state; values are the text's sourceId, checked again when the batch is sent.
    private val awaitingPreferences = mutableListOf<Pair<String, ThreadSummary>>()
    private val pending = LinkedHashMap<TextKey, String>()
    private val failed = LinkedHashMap<TextKey, String>()
    private val requested = HashSet<TextKey>()
    /** Sent and not yet answered; one answered without a translation is not sent again. */
    private val outstanding = HashSet<TextKey>()
    private var session = SupervisorJob(viewModelScope.coroutineContext.job)
    private var batchTimer: Job? = null

    val translations: StateFlow<Map<Pair<String, String>, CardTranslation>> =
        combine(config, translateOn, this.preferences, cards, results) { config, on, preferences, cards, results ->
            if (config == null || !on || preferences == null) return@combine emptyMap()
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
            toggleState.filterNotNull().first()
            awaitingPreferences.toList().also { awaitingPreferences.clear() }
                .forEach { (sourceKey, summary) -> onCardVisible(sourceKey, summary) }
        }
    }

    fun onCardVisible(sourceKey: String, summary: ThreadSummary) {
        if (config.value == null) return
        val preferences = preferences.value?.takeIf { toggleState.value != null } ?: run {
            awaitingPreferences += sourceKey to summary
            return
        }
        if (preferences[summary.sourceId]?.translateList != true) return
        val presentation = summary.cardPresentation(summary.cardContent(alwaysUseRawImage = false))
        cards.update {
            it + ((sourceKey to summary.id) to Card(summary.sourceId, presentation.title, presentation.preview))
        }
        // Switched off, the card is only remembered, ready for the switch to come back on.
        if (toggleState.value != true) return
        queue(sourceKey, summary.sourceId, presentation.title, presentation.preview)
        scheduleBatch()
    }

    private fun queue(sourceKey: String, sourceId: String, title: String?, preview: String?) {
        listOfNotNull(title, preview)
            .map { sourceKey to it }
            .filterNot { it in requested || it in failed }
            .forEach { pending[it] = sourceId }
    }

    fun toggle() {
        if (translateOn.value) turnOff() else turnOn()
    }

    /** Cancels what is waiting or running, so nothing more is billed; what has arrived stays. */
    fun turnOff() {
        stopRequests()
        failed.clear()
        _error.value = null
        setToggle(false)
    }

    private fun turnOn() {
        setToggle(true)
        cards.value.forEach { (key, card) -> queue(key.first, card.sourceId, card.title, card.preview) }
        batchTimer?.cancel()
        send()
    }

    private fun setToggle(enabled: Boolean) {
        sessionToggle.value = enabled
        viewModelScope.launch {
            try {
                saveToggle(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("collection toggle", e)
            }
        }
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
        outstanding += batch.keys
        val sentIn = session
        batch.keys.groupBy({ it.first }, { it.second }).forEach { (sourceKey, texts) ->
            inFlight.update { it + 1 }
            viewModelScope.launch(session) {
                try {
                    val show = { part: Map<String, String> ->
                        if (sentIn === session) {
                            results.update { current -> current + part.mapKeys { (text, _) -> sourceKey to text } }
                        }
                    }
                    show(translate(sourceKey, texts, show))
                    if (sentIn === session) texts.forEach { outstanding -= sourceKey to it }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // What arrived before the failure stays; only the rest is sent again.
                    texts.map { sourceKey to it }.filterNot { it in results.value }.forEach { key ->
                        requested -= key
                        failed[key] = batch.getValue(key)
                    }
                    if (_error.value == null) {
                        _error.value = e as? AiError ?: AiError.BadResponse.also { log("translate", e) }
                    }
                } finally {
                    // A reset already zeroed the count for requests of an earlier session.
                    if (sentIn === session) inFlight.update { it - 1 }
                }
            }
        }
    }

    // Class name only: messages can quote forum text.
    private fun log(what: String, e: Exception) {
        Logger.getLogger("TimelineTranslationViewModel").warning("$what: ${e.javaClass.simpleName}")
    }

    private fun stopRequests() {
        session.cancel()
        session = SupervisorJob(viewModelScope.coroutineContext.job)
        batchTimer = null
        pending.clear()
        requested -= outstanding.filterNot { it in results.value }.toSet()
        outstanding.clear()
        inFlight.value = 0
    }

    private fun reset() {
        stopRequests()
        failed.clear()
        requested.clear()
        cards.value = emptyMap()
        results.value = emptyMap()
        _error.value = null
    }
}
