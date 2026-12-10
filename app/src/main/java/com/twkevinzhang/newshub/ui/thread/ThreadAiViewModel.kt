package com.twkevinzhang.newshub.ui.thread

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.twkevinzhang.data.AiCacheRepository
import com.twkevinzhang.data.AiSummary
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.newshub.ai.AiConfig
import com.twkevinzhang.newshub.ai.AiConfigStore
import com.twkevinzhang.newshub.ai.AiError
import com.twkevinzhang.newshub.ai.SUMMARY_THRESHOLD
import com.twkevinzhang.newshub.ai.Summarizer
import com.twkevinzhang.newshub.ai.Translator
import com.twkevinzhang.newshub.ai.summaryReplyCount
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val BATCH_WINDOW_MILLIS = 300L

/** How long a finished summary waits for the cache to show it before giving up the spinner. */
private const val SUMMARY_CACHE_WAIT_MILLIS = 2_000L

sealed interface SummaryUi {
    data object Hidden : SummaryUi
    data object Offer : SummaryUi
    data object Loading : SummaryUi
    data class Ready(val content: String, val coveredCount: Int, val stale: Boolean) : SummaryUi
    data class Failed(val error: AiError) : SummaryUi
}

/** Translates everything loaded of the thread, what is in view first, and summarizes on request. */
@HiltViewModel
class ThreadAiViewModel internal constructor(
    private val sourceId: String,
    private val config: StateFlow<AiConfig?>,
    preferences: Flow<Map<String, SourceAiPreference>>,
    threadToggle: Flow<Boolean?>,
    private val saveThreadToggle: suspend (Boolean) -> Unit,
    private val translate: suspend (
        texts: List<String>,
        onPartial: (Map<String, String>) -> Unit,
    ) -> Map<String, String>,
    cachedSummary: Flow<AiSummary?>,
    private val requestSummary: suspend (posts: List<Post>) -> Unit,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        configStore: AiConfigStore,
        preferenceStore: PreferenceStore,
        cache: AiCacheRepository,
        translator: Translator,
        summarizer: Summarizer,
    ) : this(ThreadRef(savedStateHandle), configStore, preferenceStore, cache, translator, summarizer)

    private constructor(
        thread: ThreadRef,
        configStore: AiConfigStore,
        preferenceStore: PreferenceStore,
        cache: AiCacheRepository,
        translator: Translator,
        summarizer: Summarizer,
    ) : this(
        sourceId = thread.sourceId,
        config = configStore.config,
        preferences = preferenceStore.sourceAiPreferences,
        threadToggle = cache.observeThreadTranslate(thread.sourceKey, thread.threadId).nullOnFailure("thread toggle"),
        saveThreadToggle = { enabled -> cache.setThreadTranslate(thread.sourceKey, thread.threadId, enabled) },
        translate = { texts, onPartial -> translator.translate(thread.sourceKey, texts, onPartial) },
        cachedSummary = cache.observeSummary(thread.sourceKey, thread.threadId),
        requestSummary = { posts -> summarizer.summarize(thread.sourceKey, thread.threadId, posts) },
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

    private val inFlight = MutableStateFlow(0)

    /** True while a translation the user is waiting for is on its way. */
    val translating: StateFlow<Boolean> = combine(config, translateOn, inFlight) { config, on, count ->
        config != null && on && count > 0
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val translation: StateFlow<PostTranslation?> =
        combine(config, translateOn, this.preferences, results) { config, on, preferences, results ->
            if (config == null || !on) return@combine null
            // Names and the like come back unchanged; showing them again only repeats the line.
            val changed = results.filter { (original, translated) -> translated.trim() != original.trim() }
            PostTranslation(changed, preferences[sourceId]?.display ?: TranslationDisplay.REPLACE)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val title: StateFlow<String?> = combine(translation, titleText) { translation, title ->
        title?.let { translation?.byText?.get(it) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val cachedSummary = cachedSummary.nullOnFailure("summary").stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val loadedCount = MutableStateFlow(0)

    /** Loading or Failed while a run is in progress or unsettled; null shows the cache or the offer. */
    private val summaryRun = MutableStateFlow<SummaryUi?>(null)
    private var loadedPosts: List<Post> = emptyList()
    private var summaryJob: Job? = null

    val summary: StateFlow<SummaryUi> =
        combine(config, this.cachedSummary, loadedCount, summaryRun, ::summaryUi)
            .stateIn(viewModelScope, SharingStarted.Eagerly, SummaryUi.Hidden)

    // Main-thread state.
    private var lastVisible: List<String> = emptyList()
    private var loadedTexts: List<String> = emptyList()
    private var paused = false
    private val pending = LinkedHashSet<String>()
    private val failed = LinkedHashSet<String>()
    private val requested = HashSet<String>()
    /** Sent and not yet answered; one answered without a translation is not sent again. */
    private val outstanding = HashSet<String>()
    private var session = SupervisorJob(viewModelScope.coroutineContext.job)
    private var batchTimer: Job? = null

    private val active get() = config.value != null && translateOn.value && !paused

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

    /** The thread as loaded so far, comments from expanded continuations included. */
    fun onPostsLoaded(posts: List<Post>) {
        loadedPosts = posts
        loadedCount.value = summaryReplyCount(posts)
        loadedTexts = posts
            .flatMap { post -> listOf(post.content) + post.comments.map { it.content } }
            .flatMap { paragraphs -> paragraphs.textBlocks().map { it.text } }
        queue(emptyList())
    }

    /** While paused nothing is sent, and what is running is cancelled: novel mode shows only originals. */
    fun setPaused(paused: Boolean) {
        this.paused = paused
        if (paused) stopRequests() else queue(lastVisible)
    }

    /** Only from a tap: on the offer, a stale summary, or a failure. */
    fun summarize() {
        if (summaryJob?.isActive == true) return
        val state = summaryUi(config.value, cachedSummary.value, loadedCount.value, summaryRun.value)
        val allowed = state == SummaryUi.Offer || state is SummaryUi.Failed || (state as? SummaryUi.Ready)?.stale == true
        if (!allowed) return
        val posts = loadedPosts
        val before = cachedSummary.value
        summaryRun.value = SummaryUi.Loading
        summaryJob = viewModelScope.launch {
            try {
                requestSummary(posts)
                // Keep the spinner until the cache shows the new summary, instead of flashing the old state.
                withTimeoutOrNull(SUMMARY_CACHE_WAIT_MILLIS) { cachedSummary.first { it != before } }
                summaryRun.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                summaryRun.value = SummaryUi.Failed(e as? AiError ?: AiError.BadResponse.also { log("summarize", e) })
            }
        }
    }

    fun toggle() {
        if (translateOn.value) turnOff() else setToggle(true)
    }

    /** Always off, whatever the current state; settles a failure, and turning on again is the retry. */
    fun turnOff() {
        stopRequests()
        _error.value = null
        failed.clear()
        setToggle(false)
    }

    private fun setToggle(enabled: Boolean) {
        sessionToggle.value = enabled
        viewModelScope.launch {
            try {
                saveThreadToggle(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("thread toggle", e)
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

    /** Contents shown over the list (replies dialog, quote preview); not replayed later. */
    fun onOverlayVisible(contents: List<List<Paragraph>>) {
        queue(contents.flatMap { paragraphs -> paragraphs.textBlocks().map { it.text } })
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
        (texts + loadedTexts).filterNot { it in requested || it in failed || it in results.value }.forEach(pending::add)
        if (pending.isEmpty() || _error.value != null || batchTimer?.isActive == true) return
        batchTimer = viewModelScope.launch(session) {
            delay(BATCH_WINDOW_MILLIS)
            send()
        }
    }

    private fun send() {
        if (_error.value != null || !active || pending.isEmpty()) return
        // What is on screen goes first, in screen order.
        val onScreen = lastVisible.withIndex().associate { (index, text) -> text to index }
        val texts = pending.sortedBy { onScreen[it] ?: onScreen.size }
        pending.clear()
        requested += texts
        outstanding += texts
        val sentIn = session
        inFlight.update { it + 1 }
        viewModelScope.launch(session) {
            try {
                val show = { part: Map<String, String> -> if (sentIn === session) results.update { it + part } }
                val translated = translate(texts) { show(it) }
                show(translated)
                if (sentIn === session) outstanding -= texts.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // What arrived before the failure stays; only the rest is sent again.
                val missing = texts.filterNot { it in results.value }
                requested -= missing.toSet()
                if (!active) return@launch
                failed += missing
                if (_error.value == null) _error.value = e as? AiError ?: AiError.BadResponse.also { log("translate", e) }
            } finally {
                // A reset already zeroed the count for requests of an earlier session.
                if (sentIn === session) inFlight.update { it - 1 }
            }
        }
    }

    /** Cancels what is waiting or running, so nothing more is billed; what has arrived stays. */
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
        results.value = emptyMap()
        _error.value = null
        summaryJob?.cancel()
        summaryJob = null
        summaryRun.value = null
    }
}

private fun summaryUi(config: AiConfig?, cached: AiSummary?, count: Int, run: SummaryUi?): SummaryUi = when {
    config == null -> SummaryUi.Hidden
    run != null -> run
    cached != null -> SummaryUi.Ready(cached.content, cached.coveredCount, stale = count > cached.coveredCount)
    count > SUMMARY_THRESHOLD -> SummaryUi.Offer
    else -> SummaryUi.Hidden
}

private class ThreadRef(savedStateHandle: SavedStateHandle) {
    val sourceId: String = checkNotNull(savedStateHandle["sourceId"])
    val sourceKey: String = checkNotNull(savedStateHandle["sourceKey"])
    val threadId: String = checkNotNull(savedStateHandle["threadId"])
}

/** A Room failure reads as "never set" (the Source default, no summary) instead of crashing. */
private fun <T> Flow<T?>.nullOnFailure(what: String): Flow<T?> = catch { e ->
    log(what, e)
    emit(null)
}

/** Class name only: messages can quote forum text. */
private fun log(what: String, e: Throwable) =
    Logger.getLogger("ThreadAiViewModel").warning("$what: ${e.javaClass.simpleName}")
