package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.SmartCollectionRepository
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.feature.search.GlobalSearchContract.Effect
import ai.saniou.thread.feature.search.GlobalSearchContract.Event
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * User-facing strings the Global search holder needs. The composition root resolves them so
 * the holder stays Compose-free.
 */
fun interface GlobalSearchTextResolver {
    suspend fun searchFailed(): String
}

/**
 * The narrow dependency set of the Global search screen. Every collaborator is passed by the
 * composition root; nothing is looked up through a service locator.
 */
data class GlobalSearchDependencies(
    val searchLocalContent: suspend (query: String, types: Set<GlobalSearchType>) -> GlobalSearchResponse,
    val observeWorkspaceSession: () -> Flow<WorkspaceSession>,
    val updateWorkspaceSession: suspend ((WorkspaceSession) -> WorkspaceSession) -> Unit,
    val smartCollectionRepository: SmartCollectionRepository,
    /** Source ids that advertise remote suggestions; empty disables the feature. */
    val suggestionSourceIds: List<String> = emptyList(),
    val loadSuggestions: (suspend (sourceId: String, keyword: String) -> Result<List<SearchSuggestion>>)? = null,
    /** Epoch millis for the persisted workspace timestamp; injected by the composition root. */
    val now: () -> Long,
    val texts: GlobalSearchTextResolver,
) {
    val supportsSuggestions: Boolean =
        loadSuggestions != null && suggestionSourceIds.isNotEmpty()
}

/**
 * Owns Global search orchestration: restoring the persisted query, debouncing local search,
 * merging best-effort per-source suggestions, smart-collection paging and one-shot effects.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [GlobalSearchReducer].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GlobalSearchStateHolder(
    private val dependencies: GlobalSearchDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        GlobalSearchUiState(supportsSuggestions = dependencies.supportsSuggestions),
    )
    val state: StateFlow<GlobalSearchUiState> = _state.asStateFlow()

    private val _effects = Channel<Effect>(Channel.BUFFERED)
    val effects: Flow<Effect> = _effects.receiveAsFlow()

    private var searchJob: Job? = null
    private var suggestionJob: Job? = null
    private var restored = false

    /** Paging results for the active smart collection; empty while the free-text form is used. */
    private val collectionResults: Flow<PagingData<GlobalSearchResult>> = state
        .map { snapshot -> snapshot.activeCollectionId }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(PagingData.empty())
            } else {
                dependencies.smartCollectionRepository.resolvePaging(id)
            }
        }
        .cachedIn(scope)

    init {
        // One stable flow installed into the single state object; the active collection swaps
        // the pager inside it, so the list keeps one LazyPagingItems instance.
        dispatch(GlobalSearchAction.CollectionPagingChanged(collectionResults))
        scope.launch {
            dependencies.observeWorkspaceSession().collect { value ->
                if (restored) return@collect
                restored = true
                dispatch(
                    GlobalSearchAction.SessionRestored(
                        query = value.globalSearchQuery,
                        activeCollectionId = value.activeSmartCollectionId,
                    ),
                )
                if (value.activeSmartCollectionId == null) {
                    scheduleSearch(immediate = true)
                    scheduleSuggestions()
                }
            }
        }
        scope.launch {
            dependencies.smartCollectionRepository.observeCollections().collect { collections ->
                dispatch(GlobalSearchAction.CollectionsLoaded(collections))
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.QueryChanged -> {
                dispatch(GlobalSearchAction.QueryChanged(event.value))
                persistSearchState()
                scheduleSearch()
                scheduleSuggestions()
            }

            is Event.TypeToggled -> {
                dispatch(GlobalSearchAction.TypeToggled(event.type))
                scheduleSearch(immediate = true)
            }

            Event.Retry -> scheduleSearch(immediate = true)

            Event.Clear -> {
                searchJob?.cancel()
                suggestionJob?.cancel()
                dispatch(GlobalSearchAction.Cleared)
                persistSearchState()
            }

            Event.MessageShown -> dispatch(GlobalSearchAction.MessageShown)

            is Event.ApplyCollection -> applyCollection(event.id)

            is Event.OpenRemoteSearch -> scope.launch {
                _effects.send(
                    Effect.OpenSourceSearch(
                        sourceId = event.suggestion.sourceId,
                        query = event.suggestion.text,
                    ),
                )
            }
        }
    }

    fun open(result: GlobalSearchResult) {
        scope.launch { _effects.send(Effect.OpenResult(result)) }
    }

    private fun applyCollection(id: String?) {
        searchJob?.cancel()
        if (id == null) {
            dispatch(GlobalSearchAction.CollectionCleared)
            persistSearchState()
            scheduleSearch(immediate = true)
            return
        }
        val collection = state.value.smartCollections.firstOrNull { it.id == id } ?: return
        dispatch(GlobalSearchAction.CollectionApplied(id, collection))
        persistSearchState()
    }

    private fun scheduleSearch(immediate: Boolean = false) {
        searchJob?.cancel()
        val snapshot = state.value
        if (snapshot.activeCollectionId != null) return
        if (snapshot.query.trim().length < MIN_QUERY_LENGTH || snapshot.selectedTypes.isEmpty()) {
            dispatch(GlobalSearchAction.SearchCleared)
            return
        }
        searchJob = scope.launch {
            if (!immediate) delay(SEARCH_DEBOUNCE_MILLIS)
            val current = state.value
            dispatch(GlobalSearchAction.SearchStarted)
            runCatching { dependencies.searchLocalContent(current.query, current.selectedTypes) }
                .fold(
                    onSuccess = { response ->
                        dispatch(GlobalSearchAction.SearchSucceeded(response))
                    },
                    onFailure = { error ->
                        dispatch(
                            GlobalSearchAction.SearchFailed(
                                error.message ?: dependencies.texts.searchFailed(),
                            ),
                        )
                    },
                )
        }
    }

    /**
     * Suggestions are remote and best-effort: debounce, cancel on every new query,
     * clear on blank input or an active smart collection, and never block local search.
     */
    private fun scheduleSuggestions() {
        suggestionJob?.cancel()
        if (!dependencies.supportsSuggestions) return
        val loadSuggestions = dependencies.loadSuggestions ?: return
        val snapshot = state.value
        val keyword = snapshot.query.trim()
        if (keyword.length < MIN_QUERY_LENGTH || snapshot.activeCollectionId != null) {
            dispatch(GlobalSearchAction.SuggestionsCleared)
            return
        }
        suggestionJob = scope.launch {
            delay(SUGGESTION_DEBOUNCE_MILLIS)
            if (state.value.query.trim() != keyword) return@launch
            val merged = buildList {
                dependencies.suggestionSourceIds.forEach { sourceId ->
                    loadSuggestions(sourceId, keyword)
                        .getOrNull()
                        .orEmpty()
                        .take(SUGGESTIONS_PER_SOURCE)
                        .forEach(::add)
                }
            }
            if (state.value.query.trim() != keyword) return@launch
            dispatch(GlobalSearchAction.SuggestionsLoaded(keyword, merged))
        }
    }

    private fun persistSearchState() {
        val snapshot = state.value
        scope.launch {
            dependencies.updateWorkspaceSession { current ->
                current.copy(
                    globalSearchQuery = snapshot.query,
                    activeSmartCollectionId = snapshot.activeCollectionId,
                    updatedAtEpochMillis = dependencies.now(),
                )
            }
        }
    }

    private fun dispatch(action: GlobalSearchAction) {
        _state.update { GlobalSearchReducer.reduce(it, action) }
    }

    companion object {
        const val MIN_QUERY_LENGTH = 2
        const val SEARCH_DEBOUNCE_MILLIS = 260L
        const val SUGGESTION_DEBOUNCE_MILLIS = 280L
        const val SUGGESTIONS_PER_SOURCE = 3
    }
}
