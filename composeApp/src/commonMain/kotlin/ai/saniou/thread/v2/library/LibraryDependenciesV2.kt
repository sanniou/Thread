package ai.saniou.thread.v2.library

import ai.saniou.thread.domain.model.bookmark.Bookmark

/**
 * The narrow port the Library page needs. The production adapter reads one
 * repository keyset page ([ai.saniou.thread.domain.repository.BookmarkQueryRepository])
 * per call and syncs the Reader article state; previews and tests supply fakes.
 * The query carries an opaque [ai.saniou.thread.domain.paging.PageAnchor]; a
 * stale token surfaces as `StalePageToken` so the store can restart instead of
 * reusing it.
 *
 * [remove] takes the row, not just its id: the adapter needs the stored payload
 * to know whether this bookmark is a Reader article (and must clear the article's
 * bookmark flag too).
 */
interface LibraryDependenciesV2 {
    suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2>

    /** Deletes one bookmark. Failure restores the row through [LibraryEventV2.RemoveFailed]. */
    suspend fun remove(item: LibraryItemV2): Result<Unit>

    /** Undo: re-creates the stored bookmark (and its Reader flag) through the repository. */
    suspend fun restore(bookmark: Bookmark): Result<Unit>

    /** Navigation is a host concern; the page only reports the item. */
    fun openItem(item: LibraryItemV2) = Unit

    /** Copies a stored link; the host owns the clipboard. */
    fun copyLink(link: String) = Unit

    /** Opens a stored link (link/image/media bookmark) in the platform browser. */
    fun openLink(link: String) = Unit
}
