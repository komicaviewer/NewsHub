package com.twkevinzhang.newshub.ui.collection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.extension_api.SourceFailure
import com.twkevinzhang.extension_api.SourceFailureException
import com.twkevinzhang.extension_api.SourceFailures
import com.twkevinzhang.extension_api.SourceIdentity
import com.twkevinzhang.extension_api.model.Board
import com.twkevinzhang.extension_api.model.BoardCategory
import com.twkevinzhang.extension_api.model.BoardPageRequest
import com.twkevinzhang.extension_api.model.BoardQuery
import com.twkevinzhang.extension_loader.ExtensionLoader
import javax.inject.Inject

private const val SEARCH_DEBOUNCE_MILLIS = 300L
private const val BOARD_PAGE_SIZE = 30

data class SourceWithBoards(
    val source: Source,
    val boards: List<Board>,
    val categories: List<BoardCategory> = emptyList(),
    val nextPageToken: String? = null,
    val isAppending: Boolean = false,
    val isFromCache: Boolean = false,
    val appendFailure: Throwable? = null,
    val catalogInfo: com.twkevinzhang.extension_api.model.BoardCatalogInfo? = null,
)

data class SelectedBoard(
    val sourceId: String,
    val sourceKey: String,
    val boardUrl: String,
    val boardName: String,
    val sourceIdentity: SourceIdentity? = null,
) {
    val key: String get() = selectedBoardKey(sourceKey, boardUrl)
}

/** A source-level board request failure, retained so the UI can explain what can be retried. */
data class BoardLoadFailure(
    val source: Source,
    val failure: SourceFailure,
)

sealed interface BoardPickerUiState {
    data object Loading : BoardPickerUiState
    data object NoExtensions : BoardPickerUiState

    data class Content(
        val sources: List<SourceWithBoards>,
        val allSources: List<Source> = sources.map(SourceWithBoards::source),
        val query: String = "",
        val selectedSourceId: String? = null,
        val selectedCategoryId: String? = null,
        val isRefreshing: Boolean = false,
        val failures: List<BoardLoadFailure> = emptyList(),
    ) : BoardPickerUiState

    data class AllSourcesFailed(
        val failures: List<BoardLoadFailure>,
        val allSources: List<Source> = failures.map(BoardLoadFailure::source),
        val query: String = "",
        val selectedSourceId: String? = null,
        val selectedCategoryId: String? = null,
    ) : BoardPickerUiState
}

internal data class SourceBoardLoadResult(
    val source: Source,
    val boards: List<Board> = emptyList(),
    val categories: List<BoardCategory> = emptyList(),
    val nextPageToken: String? = null,
    val isFromCache: Boolean = false,
    val failure: BoardLoadFailure? = null,
    val catalogInfo: com.twkevinzhang.extension_api.model.BoardCatalogInfo? = null,
)

/** Stable identity used for selection across sources whose board URLs may overlap. */
fun selectedBoardKey(sourceId: String, boardUrl: String): String = "$sourceId:$boardUrl"

fun selectedBoardCountsBySource(
    sources: List<SourceWithBoards>,
    selectedKeys: Set<String>,
): Map<String, Int> = sources.associate { (source, boards) ->
    source.id to boards.count { selectedBoardKey(source.id, it.url) in selectedKeys }
}

internal fun boardPickerUiState(
    sources: List<Source>,
    results: List<SourceBoardLoadResult>,
    allSources: List<Source> = sources,
    query: String = "",
    selectedSourceId: String? = null,
    selectedCategoryId: String? = null,
    allowEmptyContent: Boolean = false,
): BoardPickerUiState {
    if (sources.isEmpty()) return BoardPickerUiState.NoExtensions

    val failures = results.mapNotNull(SourceBoardLoadResult::failure)
    val hasVisibleResult = results.any { it.failure == null || it.boards.isNotEmpty() }
    if (!hasVisibleResult && !allowEmptyContent) {
        return BoardPickerUiState.AllSourcesFailed(
            failures = failures,
            allSources = allSources,
            query = query,
            selectedSourceId = selectedSourceId,
            selectedCategoryId = selectedCategoryId,
        )
    }

    return BoardPickerUiState.Content(
        sources = results.map {
            SourceWithBoards(
                source = it.source,
                boards = it.boards,
                categories = it.categories,
                nextPageToken = it.nextPageToken,
                isFromCache = it.isFromCache,
                catalogInfo = it.catalogInfo,
            )
        },
        allSources = allSources,
        query = query,
        selectedSourceId = selectedSourceId,
        selectedCategoryId = selectedCategoryId,
        failures = failures,
    )
}

@HiltViewModel
class BoardPickerViewModel @Inject constructor(
    private val extensionLoader: ExtensionLoader,
    private val cache: BoardCatalogCache,
    private val sessionManager: com.twkevinzhang.newshub.auth.SourceSessionManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow<BoardPickerUiState>(BoardPickerUiState.Loading)
    val uiState = _uiState.asStateFlow()
    private var installedSources: List<Source> = emptyList()
    private val pool = com.twkevinzhang.newshub.ui.boards.BoardCatalogControllerPool(cache, viewModelScope,
        onInvalidated = { source, failure ->
            if (failure.code == com.twkevinzhang.extension_api.SourceFailureCode.TRUST_INACTIVE) sessionManager.invalidateCatalogContext(source.id)
            else sessionManager.markExpired(source.id, keepAnonymousCatalog = false)
        }, onChanged = { publish() })
    private val controllers get() = pool.controllers
    private var query = ""
    private var selectedSourceId: String? = null
    private var selectedCategoryId: String? = null

    init {
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(extensionLoader.sourcesFlow, sessionManager.catalogContexts) { sources, contexts ->
                sources to contexts
            }.collect { (sources, contexts) ->
                installedSources = sources
                sessionManager.resumeAnonymousCatalogs(sources)
                if (sources.none { it.id == selectedSourceId }) {
                    selectedSourceId = null
                    selectedCategoryId = null
                }
                val eligible = contexts.filterKeys { id -> sources.any { it.id == id && (!it.needsLogin || sessionManager.stateFor(id) == com.twkevinzhang.extension_api.AuthState.SignedIn) } }
                pool.reconcile(sources, eligible, ::requestQuery)
            }
        }
    }
    override fun onCleared() { pool.close(); super.onCleared() }

    fun updateQuery(value: String) {
        if (query == value) return
        query = value
        updateRequests()
    }
    fun selectSource(sourceId: String?) {
        selectedSourceId = sourceId
        selectedCategoryId = null
        updateRequests()
    }
    fun selectCategory(categoryId: String?) {
        selectedCategoryId = categoryId
        updateRequests()
    }
    fun retry() { targetControllers().forEach { it.retry() } }
    fun refresh() { targetControllers().forEach { it.refresh() } }
    fun retrySource(sourceId: String) { controllers[sourceId]?.retry() }
    fun loadNextPage(sourceId: String) { controllers[sourceId]?.loadMore() }
    private fun requestQuery(sourceId: String) = BoardQuery(query.trim(), selectedCategoryId.takeIf { selectedSourceId == sourceId })
    private fun targetControllers() = controllers.filterKeys { selectedSourceId == null || it == selectedSourceId }.values
    private fun updateRequests() {
        controllers.forEach { (id, controller) ->
            if (selectedSourceId == null || selectedSourceId == id) controller.setQuery(requestQuery(id))
        }
        publish()
    }
    private fun publish() {
        val sources = installedSources.filter { selectedSourceId == null || it.id == selectedSourceId }
        val results = sources.map { source ->
            val state = controllers[source.id]?.state?.value
            SourceBoardLoadResult(source, state?.boards.orEmpty(), state?.categories.orEmpty(), state?.nextPageToken,
                state?.isRecentFallback ?: false,
                (state?.firstPageFailure ?: if (state == null) com.twkevinzhang.extension_api.SourceFailure(
                    if (source is com.twkevinzhang.extension_api.AuthenticatedSource) com.twkevinzhang.extension_api.SourceFailureCode.AUTH_REQUIRED
                    else com.twkevinzhang.extension_api.SourceFailureCode.TRUST_INACTIVE) else null)?.let { BoardLoadFailure(source, it) },
                state?.catalogInfo,
            )
        }
        val base = boardPickerUiState(sources, results, installedSources, query, selectedSourceId, selectedCategoryId, true)
        _uiState.value = if (base is BoardPickerUiState.Content) base.copy(
            isRefreshing = targetControllers().any { it.state.value.firstPageLoading },
            sources = base.sources.map { group ->
                val state = controllers[group.source.id]?.state?.value
                group.copy(isAppending = state?.moreLoading ?: false,
                    appendFailure = state?.moreFailure?.let(::SourceFailureException))
            },
        ) else base
    }
}
