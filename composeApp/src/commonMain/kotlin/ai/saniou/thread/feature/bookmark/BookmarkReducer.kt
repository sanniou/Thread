package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the Bookmark screen, including async completions. */
sealed interface BookmarkAction {
    data class SearchQueryChanged(val query: String) : BookmarkAction
    data class TagSelected(val tag: Tag) : BookmarkAction
    data class TagDeselected(val tag: Tag) : BookmarkAction
    data class TagsLoaded(val tags: List<Tag>) : BookmarkAction
    data object SelectionModeToggled : BookmarkAction
    data class BookmarkSelectionToggled(val bookmarkId: String) : BookmarkAction
    data class BookmarksPagingDataReplaced(
        val pagingData: Flow<PagingData<Bookmark>>,
    ) : BookmarkAction
    /** Bulk delete finished (or was abandoned): leave selection mode and drop the selection. */
    data object SelectionCleared : BookmarkAction
}

/**
 * Pure, synchronous state transitions for Bookmark.
 *
 * No coroutines, repositories or Compose here: given the same state and action the result is
 * always identical, which is what makes the screen cheap to test.
 */
object BookmarkReducer {

    fun reduce(state: BookmarkUiState, action: BookmarkAction): BookmarkUiState = when (action) {
        is BookmarkAction.SearchQueryChanged -> state.copy(searchQuery = action.query)

        is BookmarkAction.TagSelected ->
            if (action.tag in state.selectedTags) {
                state
            } else {
                state.copy(selectedTags = state.selectedTags + action.tag)
            }

        is BookmarkAction.TagDeselected ->
            state.copy(selectedTags = state.selectedTags - action.tag)

        is BookmarkAction.TagsLoaded -> state.copy(allTags = action.tags)

        BookmarkAction.SelectionModeToggled -> state.copy(
            isSelectionMode = !state.isSelectionMode,
            // Toggling selection mode always starts from an empty selection.
            selectedBookmarks = emptySet(),
        )

        is BookmarkAction.BookmarkSelectionToggled -> state.copy(
            selectedBookmarks = if (action.bookmarkId in state.selectedBookmarks) {
                state.selectedBookmarks - action.bookmarkId
            } else {
                state.selectedBookmarks + action.bookmarkId
            },
        )

        is BookmarkAction.BookmarksPagingDataReplaced ->
            state.copy(bookmarksPagingData = action.pagingData)

        BookmarkAction.SelectionCleared -> state.copy(
            isSelectionMode = false,
            selectedBookmarks = emptySet(),
        )
    }
}
