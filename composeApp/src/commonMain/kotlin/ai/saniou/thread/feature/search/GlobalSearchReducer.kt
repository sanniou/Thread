package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the Global search screen, including async completions. */
sealed interface GlobalSearchAction {
    data class QueryChanged(val value: String) : GlobalSearchAction
    data class TypeToggled(val type: GlobalSearchType) : GlobalSearchAction
    data object Cleared : GlobalSearchAction
    data object MessageShown : GlobalSearchAction

    data class SessionRestored(
        val query: String,
        val activeCollectionId: String?,
    ) : GlobalSearchAction

    data class CollectionsLoaded(val collections: List<SmartCollection>) : GlobalSearchAction

    data class CollectionApplied(
        val id: String,
        val collection: SmartCollection,
    ) : GlobalSearchAction
    data object CollectionCleared : GlobalSearchAction

    data object SearchStarted : GlobalSearchAction
    data class SearchSucceeded(val response: GlobalSearchResponse) : GlobalSearchAction
    data class SearchFailed(val message: String) : GlobalSearchAction
    /** The query/filter combination cannot search: drop the previous response. */
    data object SearchCleared : GlobalSearchAction

    /**
     * Installs the collection paging flow. Dispatched by the holder with a flow it built; the
     * reducer only copies it into state and never collects or launches anything.
     */
    data class CollectionPagingChanged(
        val collectionResults: Flow<PagingData<GlobalSearchResult>>,
    ) : GlobalSearchAction

    data class SuggestionsLoaded(
        val keyword: String,
        val suggestions: List<SearchSuggestion>,
    ) : GlobalSearchAction
    data object SuggestionsCleared : GlobalSearchAction
}

/**
 * Pure, synchronous state transitions for Global search.
 *
 * No coroutines, repositories, clocks or Compose here: the same state and action always
 * produce the same result, which is what makes the screen cheap to test.
 */
object GlobalSearchReducer {

    const val MAX_QUERY_LENGTH = 240
    const val MAX_SUGGESTIONS = 8

    fun reduce(state: GlobalSearchUiState, action: GlobalSearchAction): GlobalSearchUiState =
        when (action) {
            is GlobalSearchAction.QueryChanged -> state.copy(
                query = action.value.take(MAX_QUERY_LENGTH),
                message = null,
                activeCollectionId = null,
            )

            is GlobalSearchAction.TypeToggled -> state.copy(
                selectedTypes = if (action.type in state.selectedTypes) {
                    state.selectedTypes - action.type
                } else {
                    state.selectedTypes + action.type
                },
            )

            // "Clear" resets the screen but keeps the loaded collections, capabilities and the
            // already-installed paging flow (a new flow would restart LazyPagingItems).
            GlobalSearchAction.Cleared -> GlobalSearchUiState(
                smartCollections = state.smartCollections,
                supportsSuggestions = state.supportsSuggestions,
                collectionResults = state.collectionResults,
            )

            GlobalSearchAction.MessageShown -> state.copy(message = null)

            is GlobalSearchAction.SessionRestored -> state.copy(
                query = action.query,
                activeCollectionId = action.activeCollectionId,
            )

            is GlobalSearchAction.CollectionsLoaded -> state.copy(
                smartCollections = action.collections,
                // A restored collection may have been deleted while the app was closed.
                activeCollectionId = state.activeCollectionId?.takeIf { id ->
                    action.collections.any { it.id == id }
                },
            )

            is GlobalSearchAction.CollectionApplied -> state.copy(
                activeCollectionId = action.id,
                query = action.collection.rules.query,
                isSearching = false,
                response = null,
                message = null,
                suggestions = emptyList(),
            )

            GlobalSearchAction.CollectionCleared -> state.copy(
                activeCollectionId = null,
                response = null,
            )

            GlobalSearchAction.SearchStarted -> state.copy(isSearching = true, message = null)

            is GlobalSearchAction.SearchSucceeded -> state.copy(
                response = action.response,
                isSearching = false,
            )

            is GlobalSearchAction.SearchFailed -> state.copy(
                isSearching = false,
                message = action.message,
            )

            GlobalSearchAction.SearchCleared -> state.copy(response = null, isSearching = false)

            is GlobalSearchAction.SuggestionsLoaded -> if (state.query.trim() == action.keyword) {
                state.copy(
                    suggestions = action.suggestions
                        .distinctBy { suggestion -> suggestion.text to suggestion.isForum }
                        .take(MAX_SUGGESTIONS),
                )
            } else {
                // Stale response: the user typed something else while this request was in flight.
                state
            }

            GlobalSearchAction.SuggestionsCleared -> state.copy(suggestions = emptyList())

            is GlobalSearchAction.CollectionPagingChanged -> state.copy(
                collectionResults = action.collectionResults,
            )
        }
}
