package ai.saniou.forum.workflow.search

import ai.saniou.forum.workflow.search.SearchContract.Event
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow

data class SearchViewModelParams(
    val sourceId: String,
    val channelId: String? = null,
    val channelName: String? = null,
    val initialQuery: String = "",
)

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [SearchStateHolder] so it can
 * be tested without Compose, Voyager or a Main dispatcher.
 */
class SearchViewModel(
    sourceId: String,
    repository: ForumSearchRepository,
    channelId: String? = null,
    channelName: String? = null,
    initialQuery: String = "",
    getSearchSuggestions: GetSearchSuggestionsUseCase? = null,
    sourceRepository: SourceRepository? = null,
) : ScreenModel {

    private val dependencies = SearchDependencies(
        sourceId = sourceId,
        repository = repository,
        channelId = channelId,
        channelName = channelName,
        initialQuery = initialQuery,
        getSearchSuggestions = getSearchSuggestions,
        sourceRepository = sourceRepository,
    )

    private val holder = SearchStateHolder(dependencies, screenModelScope)

    /** When set, search is scoped to a forum via [ForumSearchRepository.searchChannelTopics]. */
    val isChannelScoped: Boolean = dependencies.isChannelScoped

    val state: StateFlow<SearchUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)
}
