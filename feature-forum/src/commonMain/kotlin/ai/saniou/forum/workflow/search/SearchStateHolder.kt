package ai.saniou.forum.workflow.search

import ai.saniou.forum.workflow.search.SearchContract.Event
import ai.saniou.forum.workflow.search.SearchContract.SearchType
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The narrow dependency set of the Search screen. Nothing here is a service locator:
 * every collaborator is passed by the composition root.
 */
data class SearchDependencies(
    val sourceId: String,
    val repository: ForumSearchRepository,
    val channelId: String? = null,
    val channelName: String? = null,
    val initialQuery: String = "",
    val getSearchSuggestions: GetSearchSuggestionsUseCase? = null,
    val sourceRepository: SourceRepository? = null,
) {
    /** When set, search is scoped to a forum via [ForumSearchRepository.searchChannelTopics]. */
    val isChannelScoped: Boolean = !channelId.isNullOrBlank() || !channelName.isNullOrBlank()

    val supportsSuggestions: Boolean =
        sourceRepository?.getSource(sourceId)?.capabilities?.supportsSearchSuggestions == true &&
            getSearchSuggestions != null
}

/**
 * Owns Search orchestration: debouncing, paging creation and best-effort suggestions.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [SearchReducer].
 */
@OptIn(FlowPreview::class)
class SearchStateHolder(
    private val dependencies: SearchDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        SearchUiState(
            query = dependencies.initialQuery,
            supportsSuggestions = dependencies.supportsSuggestions,
            isChannelScoped = dependencies.isChannelScoped,
        ),
    )
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val searchTrigger = MutableStateFlow(dependencies.initialQuery)

    init {
        scope.launch {
            searchTrigger
                .debounce(SEARCH_DEBOUNCE_MILLIS)
                .distinctUntilChanged()
                .collectLatest(::performSearch)
        }
        if (dependencies.supportsSuggestions) {
            scope.launch {
                _state
                    .map { it.query to it.searchType }
                    .distinctUntilChanged()
                    .debounce(SUGGESTION_DEBOUNCE_MILLIS)
                    .collectLatest { (query, type) -> loadSuggestions(query, type) }
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.QueryChanged -> {
                dispatch(SearchAction.QueryChanged(event.query))
                searchTrigger.value = event.query
            }

            is Event.TypeChanged -> {
                if (dependencies.isChannelScoped) return
                dispatch(SearchAction.TypeChanged(event.type))
                val query = _state.value.query
                if (query.isNotBlank()) {
                    performSearch(query)
                }
            }

            Event.ClearQuery -> {
                dispatch(SearchAction.ClearQuery)
                searchTrigger.value = ""
            }

            is Event.ApplySuggestion -> {
                dispatch(SearchAction.SuggestionApplied(event.suggestion))
                searchTrigger.value = event.suggestion.text
            }
        }
    }

    private fun dispatch(action: SearchAction) {
        _state.update { SearchReducer.reduce(it, action) }
    }

    /**
     * Suggestions are best-effort: transport failures clear the list instead of blocking
     * the result surface, and an empty/consumed keyword clears them at once.
     */
    private suspend fun loadSuggestions(query: String, type: SearchType) {
        val keyword = query.trim()
        if (keyword.isEmpty() || keyword == _state.value.consumedSuggestionQuery) {
            dispatch(SearchAction.SuggestionsLoaded(keyword, emptyList()))
            return
        }
        val useCase = dependencies.getSearchSuggestions ?: return
        val isForum = !dependencies.isChannelScoped && type == SearchType.CHANNEL
        useCase(dependencies.sourceId, keyword, isForum)
            .onSuccess { suggestions ->
                dispatch(SearchAction.SuggestionsLoaded(keyword, suggestions))
            }
            .onFailure {
                dispatch(SearchAction.SuggestionsFailed)
            }
    }

    private fun performSearch(query: String) {
        if (query.isBlank()) return
        if (dependencies.isChannelScoped) {
            val pager = dependencies.repository.searchChannelTopics(
                sourceId = dependencies.sourceId,
                channelId = dependencies.channelId.orEmpty(),
                channelName = dependencies.channelName.orEmpty().ifBlank {
                    dependencies.channelId.orEmpty()
                },
                query = query,
            ).cachedIn(scope)
            dispatch(SearchAction.ResultsLoaded(SearchResults.Threads(pager)))
            return
        }
        when (_state.value.searchType) {
            SearchType.THREAD -> {
                val pager = dependencies.repository.searchTopics(dependencies.sourceId, query)
                    .cachedIn(scope)
                dispatch(SearchAction.ResultsLoaded(SearchResults.Threads(pager)))
            }

            SearchType.REPLY -> {
                val pager = dependencies.repository.searchComments(dependencies.sourceId, query)
                    .cachedIn(scope)
                dispatch(SearchAction.ResultsLoaded(SearchResults.Replies(pager)))
            }

            SearchType.CHANNEL -> {
                val pager = dependencies.repository.searchChannels(dependencies.sourceId, query)
                    .cachedIn(scope)
                dispatch(SearchAction.ResultsLoaded(SearchResults.Channels(pager)))
            }

            SearchType.USER -> {
                val pager = dependencies.repository.searchUsers(dependencies.sourceId, query)
                    .cachedIn(scope)
                dispatch(SearchAction.ResultsLoaded(SearchResults.Users(pager)))
            }
        }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MILLIS = 300L
        const val SUGGESTION_DEBOUNCE_MILLIS = 250L
    }
}
