package ai.saniou.thread.v2.library

/**
 * The narrow port the Library page needs. The production adapter pages
 * [ai.saniou.thread.domain.repository.BookmarkRepository] directly; previews and
 * tests supply fakes. Nothing here mentions Paging.
 */
interface LibraryDependenciesV2 {
    suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2>

    /** Deletes one bookmark. Failure restores the row through [LibraryEventV2.RemoveFailed]. */
    suspend fun remove(bookmarkId: String): Result<Unit>

    /** Navigation is a host concern; the page only reports the item. */
    fun openItem(item: LibraryItemV2) = Unit
}
