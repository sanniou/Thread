package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable UI state of the Bookmark screen.
 *
 * The paging flow is part of the state so the screen renders from one object; transitions are
 * produced only by [BookmarkReducer].
 */
data class BookmarkUiState(
    val searchQuery: String = "",
    val selectedTags: List<Tag> = emptyList(),
    val allTags: List<Tag> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val isSelectionMode: Boolean = false,
    val selectedBookmarks: Set<String> = emptySet(),
    val bookmarksPagingData: Flow<PagingData<Bookmark>> = emptyFlow(),
)
