package ai.saniou.thread.feature.bookmark

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark

interface BookmarkContract {
    sealed interface Event {
        data class OnSearchQueryChanged(val query: String) : Event
        data class OnTagSelected(val tag: Tag) : Event
        data class OnTagDeselected(val tag: Tag) : Event
        data class DeleteBookmark(val bookmark: Bookmark) : Event
        data object ToggleSelectionMode : Event
        data class ToggleBookmarkSelection(val bookmarkId: String) : Event
        data object DeleteSelectedBookmarks : Event
    }

    sealed interface Effect {
        data class ShowSnackbar(val message: String) : Effect
    }
}
