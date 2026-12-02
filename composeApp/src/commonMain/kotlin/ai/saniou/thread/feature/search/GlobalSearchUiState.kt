package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.source.SearchSuggestion

/**
 * The single immutable UI state of the Global search screen.
 *
 * Transitions are produced only by [GlobalSearchReducer]; the holder never mutates it.
 */
data class GlobalSearchUiState(
    val query: String = "",
    val selectedTypes: Set<GlobalSearchType> = GlobalSearchType.entries.toSet(),
    val response: GlobalSearchResponse? = null,
    val isSearching: Boolean = false,
    val message: String? = null,
    val smartCollections: List<SmartCollection> = emptyList(),
    val activeCollectionId: String? = null,
    /** Remote keyword suggestions merged from sources that advertise them. */
    val suggestions: List<SearchSuggestion> = emptyList(),
    val supportsSuggestions: Boolean = false,
)
