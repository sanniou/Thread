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

/**
 * The single immutable UI state of the Search screen.
 *
 * Every field is either rendered directly or is a paging source consumed by the screen.
 * Transitions are produced only by [SearchReducer]; the holder never mutates this object.
 */
data class SearchUiState(
    val query: String = "",
    val searchType: SearchType = SearchType.THREAD,
    val threadPagingData: Flow<PagingData<Topic>> = emptyFlow(),
    val replyPagingData: Flow<PagingData<Comment>> = emptyFlow(),
    val channelPagingData: Flow<PagingData<Channel>> = emptyFlow(),
    val userPagingData: Flow<PagingData<Author>> = emptyFlow(),
    /** Remote keyword suggestions for the current query; empty when unsupported/blank. */
    val suggestions: List<SearchSuggestion> = emptyList(),
    val supportsSuggestions: Boolean = false,
    /** True when search is scoped to one channel/forum; type switching is disabled. */
    val isChannelScoped: Boolean = false,
    /**
     * Query whose suggestion row was consumed by a tap. The row stays hidden until the
     * next edit. This is presentation orchestration state, not something the UI renders.
     */
    val consumedSuggestionQuery: String? = null,
)
