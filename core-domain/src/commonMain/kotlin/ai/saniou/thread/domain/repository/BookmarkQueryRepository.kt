package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.bookmark.Bookmark

/**
 * Offset-paged, database-filtered bookmark reads for the Thread 2.0 Library.
 *
 * [BookmarkRepository.getBookmarks] stays the Paging 3 surface the legacy
 * bookmark page collects. This port is the explicit `LIMIT/OFFSET` + count read
 * the v2 page needs: `type` is a real SQL predicate (`TEXT`/`QUOTE`/`LINK`/
 * `IMAGE`/`MEDIA`), keyword and tags keep the repository's existing rules, and
 * [BookmarkPage.total] is the row count for the same filter.
 */
interface BookmarkQueryRepository {
    /**
     * One page, newest first with `id` as the tie-break so equal `createdAt`
     * values do not reorder between offsets.
     */
    suspend fun getBookmarksPage(
        query: String? = null,
        tags: List<String>? = null,
        type: String? = null,
        limit: Int,
        offset: Int,
    ): BookmarkPage

    /**
     * Per-type row counts for the current keyword/tag scope (the type chip
     * itself is not applied, so every chip can show its own total).
     */
    suspend fun getBookmarkTypeCounts(query: String? = null, tags: List<String>? = null): Map<String, Int>

    /** Stored tag names, for the tag filter menu. */
    suspend fun getKnownTags(): List<String>
}

/** One bookmark page plus the matching total. */
data class BookmarkPage(
    val items: List<Bookmark> = emptyList(),
    val total: Int = 0,
)
