package ai.saniou.forum.workflow.search

import ai.saniou.forum.workflow.search.SearchContract.SearchType
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Everything that can happen to the Search screen, including async completions. */
sealed interface SearchAction {
    data class QueryChanged(val query: String) : SearchAction
    data class TypeChanged(val type: SearchType) : SearchAction
    data object ClearQuery : SearchAction
    data class SuggestionApplied(val suggestion: SearchSuggestion) : SearchAction
    data class SuggestionsLoaded(
        val keyword: String,
        val suggestions: List<SearchSuggestion>,
    ) : SearchAction
    data object SuggestionsFailed : SearchAction
    data class ResultsLoaded(val results: SearchResults) : SearchAction
}

/** A pager produced by a repository; each variant targets one result list. */
sealed interface SearchResults {
    data class Threads(val pagingData: Flow<PagingData<Topic>>) : SearchResults
    data class Replies(val pagingData: Flow<PagingData<Comment>>) : SearchResults
    data class Channels(val pagingData: Flow<PagingData<Channel>>) : SearchResults
    data class Users(val pagingData: Flow<PagingData<Author>>) : SearchResults
}

/**
 * Pure, synchronous state transitions for Search.
 *
 * No coroutines, paging collection, repositories or Compose here: given the same state and
 * action the result is always identical, which is what makes the screen cheap to test.
 */
object SearchReducer {

    const val MAX_SUGGESTIONS = 8

    fun reduce(state: SearchUiState, action: SearchAction): SearchUiState = when (action) {
        is SearchAction.QueryChanged -> state.copy(
            query = action.query,
            // Typing re-enables the suggestion row for the new keyword.
            consumedSuggestionQuery = null,
        )

        is SearchAction.TypeChanged -> if (state.isChannelScoped) {
            state
        } else {
            state.copy(
                searchType = action.type,
                consumedSuggestionQuery = null,
            )
        }

        SearchAction.ClearQuery -> state.copy(
            query = "",
            suggestions = emptyList(),
            threadPagingData = emptyFlow(),
            replyPagingData = emptyFlow(),
            channelPagingData = emptyFlow(),
            userPagingData = emptyFlow(),
            consumedSuggestionQuery = null,
        )

        is SearchAction.SuggestionApplied -> state.copy(
            query = action.suggestion.text,
            suggestions = emptyList(),
            consumedSuggestionQuery = action.suggestion.text.trim(),
        )

        is SearchAction.SuggestionsLoaded -> if (state.query.trim() == action.keyword) {
            state.copy(suggestions = action.suggestions.take(MAX_SUGGESTIONS))
        } else {
            // Stale response: the user typed something else while this request was in flight.
            state
        }

        SearchAction.SuggestionsFailed -> state.copy(suggestions = emptyList())

        is SearchAction.ResultsLoaded -> when (val results = action.results) {
            is SearchResults.Threads -> state.copy(
                // Channel-scoped search only exposes the thread list.
                searchType = if (state.isChannelScoped) SearchType.THREAD else state.searchType,
                threadPagingData = results.pagingData,
            )

            is SearchResults.Replies -> state.copy(replyPagingData = results.pagingData)
            is SearchResults.Channels -> state.copy(channelPagingData = results.pagingData)
            is SearchResults.Users -> state.copy(userPagingData = results.pagingData)
        }
    }
}
