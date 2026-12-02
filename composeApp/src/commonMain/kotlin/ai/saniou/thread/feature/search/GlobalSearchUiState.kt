package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable UI state of the Global search screen.
 *
 * Transitions are produced only by [GlobalSearchReducer]; the holder never mutates it.
 *
 * @property collectionResults paging flow for the active smart collection. The holder installs
 * one stable instance via [GlobalSearchAction.CollectionPagingChanged] and swaps the pager
 * inside it when the active collection changes, so `collectAsLazyPagingItems()` keeps one
 * instance across unrelated state changes.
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
    val collectionResults: Flow<PagingData<GlobalSearchResult>> = emptyFlow(),
)
