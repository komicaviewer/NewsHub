package com.twkevinzhang.newshub.ui.thread

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.twkevinzhang.data.AiCacheRepository
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiConfigStore
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.ai.Translator
import com.twkevinzhang.newshub.ai.textBlocks
import com.twkevinzhang.newshub.data.PreferenceStore
import com.twkevinzhang.newshub.data.SourceAiPreference
import com.twkevinzhang.newshub.data.TranslationDisplay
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private const val BATCH_WINDOW_MILLIS = 300L

/** Translates the thread's title, posts and comments as they come into view. */
@HiltViewModel
class ThreadAiViewModel internal constructor(
    private val sourceId: String,
    private val config: StateFlow<AiConfig?>,
    preferences: Flow<Map<String, SourceAiPreference>>,
    threadToggle: Flow<Boolean?>,
    private val saveThreadToggle: suspend (Boolean) -> Unit,
    private val translate: suspend (texts: List<String>) -> Map<String, String>,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        configStore: AiConfigStore,
        preferenceStore: PreferenceStore,
        cache: AiCacheRepository,
        translator: Translator,
    ) : this(ThreadRef(savedStateHandle), configStore, preferenceStore, cache, translator)

    private constructor(
        thread: ThreadRef,
        configStore: AiConfigStore,
        preferenceStore: PreferenceStore,
        cache: AiCacheRepository,
        translator: Translator,
    ) : this(
        sourceId = thread.sourceId,
        config = configStore.config,
        preferences = preferenceStore.sourceAiPreferences,
        threadToggle = cache.observeThreadTranslate(thread.sourceKey, thread.threadId).nullOnFailure(),
        saveThreadToggle = { enabled -> cache.setThreadTranslate(thread.sourceKey, thread.threadId, enabled) },
        translate = { texts -> translator.translate(thread.sourceKey, texts) },
    )

    private val preferences = preferences.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Applies the user's tap at once, and for this visit even if saving it fails. */
    private val sessionToggle = MutableStateFlow<Boolean?>(null)

    val aiEnabled: StateFlow<Boolean> = config.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, config.value != null)

    val translateOn: StateFlow<Boolean> =
        combine(sessionToggle, threadToggle, this.preferences) { session, stored, preferences ->
            session ?: stored ?: preferences[sourceId]?.translateList ?: false
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val results = MutableStateFlow<Map<String, String>>(emptyMap())
    private val titleText = MutableStateFlow<String?>(null)
    private val _error = MutableStateFlow<AiError?>(null)
    val error: StateFlow<AiError?> = _error.asStateFlow()

    val translation: StateFlow<PostTranslation?> =
        combine(config, translateOn, this.preferences, results) { config, on, preferences, results ->
            if (config == null || !on) return@combine null
            PostTranslation(results, preferences[sourceId]?.display ?: TranslationDisplay.REPLACE)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val title: StateFlow<String?> = combine(translation, titleText) { translation, title ->
        title?.let { translation?.byText?.get(it) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Main-thread state.
    private var lastVisible: List<String> = emptyList()
    private val pending = LinkedHashSet<String>()
    private val failed = LinkedHashSet<String>()
    private val requested = HashSet<String>()
    private var session = SupervisorJob(viewModelScope.coroutineContext.job)
    private var batchTimer: Job? = null

    private val active get() = config.value != null && translateOn.value

    init {
        // Other credentials or model, or none: earlier results and failures no longer apply.
        viewModelScope.launch {
            config.drop(1).collect {
                reset()
                queue(lastVisible)
            }
        }
        viewModelScope.launch { translateOn.drop(1).filter { it }.collect { queue(lastVisible) } }
    }

    fun toggle() {
        val enabled = !translateOn.value
        sessionToggle.value = enabled
        if (!enabled) {
            // Turning it off settles a failure; turning it on again is the user's retry.
            _error.value = null
            pending.clear()
            failed.clear()
        }
        viewModelScope.launch {
            try {
                saveThreadToggle(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.getLogger("ThreadAiViewModel").warning("thread toggle: ${e.javaClass.simpleName}")
            }
        }
    }

    /** The title and the contents now on screen, or about to be; the latest call is replayed. */
    fun onVisible(title: String?, contents: List<List<Paragraph>>) {
        val trimmedTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedTitle != null) titleText.value = trimmedTitle
        lastVisible = listOfNotNull(trimmedTitle) + contents.flatMap { paragraphs -> paragraphs.textBlocks().map { it.text } }
        queue(lastVisible)
    }

    /** Sends the failed texts again, plus those held back while the error was shown. */
    fun retry() {
        if (_error.value == null) return
        _error.value = null
        val again = LinkedHashSet(failed).apply { addAll(pending) }
        failed.clear()
        pending.clear()
        pending.addAll(again)
        batchTimer?.cancel()
        send()
    }

    private fun queue(texts: List<String>) {
        if (!active) return
        texts.filterNot { it in requested || it in failed || it in results.value }.forEach(pending::add)
        if (pending.isEmpty() || _error.value != null || batchTimer?.isActive == true) return
        batchTimer = viewModelScope.launch(session) {
            delay(BATCH_WINDOW_MILLIS)
            send()
        }
    }

    private fun send() {
        if (_error.value != null || !active || pending.isEmpty()) return
        val texts = pending.toList()
        pending.clear()
        requested += texts
        viewModelScope.launch(session) {
            try {
                val translated = translate(texts)
                results.update { it + translated }
            } catch (error: AiError) {
                requested -= texts.toSet()
                failed += texts
                if (_error.value == null) _error.value = error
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
        results.value = emptyMap()
        _error.value = null
    }
}

private class ThreadRef(savedStateHandle: SavedStateHandle) {
    val sourceId: String = checkNotNull(savedStateHandle["sourceId"])
    val sourceKey: String = checkNotNull(savedStateHandle["sourceKey"])
    val threadId: String = checkNotNull(savedStateHandle["threadId"])
}

/** A Room failure reads as "never set", so the Source default applies instead of crashing. */
private fun Flow<Boolean?>.nullOnFailure(): Flow<Boolean?> = catch { e ->
    Logger.getLogger("ThreadAiViewModel").warning("thread toggle: ${e.javaClass.simpleName}")
    emit(null)
}
