package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * Database-filtered bookmark reads for the Thread 2.0 Library.
 *
 * [BookmarkRepository.getBookmarks] stays the Paging 3 surface the legacy
 * bookmark page collects. This port has two explicit reads: the legacy
 * `LIMIT/OFFSET` + count page kept for the old UI, and the keyset [Page] read the
 * v2 page uses. `type` is a real SQL predicate (`TEXT`/`QUOTE`/`LINK`/`IMAGE`/
 * `MEDIA`), keyword and tags keep the repository's existing rules, and the total
 * is the row count for the same filter, never a page-size multiple.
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
     * One keyset page for the v2 Library.
     *
     * The token in [request] is the `(createdAt, id)` position of the last row of
     * the previous page, not an offset: a bookmark inserted or deleted between two
     * reads cannot skip or duplicate a surviving row. `request.limit + 1` rows are
     * read internally so [Page.next] is only returned when another row exists.
     * [Page.totalItems] comes from the same filter's count query and is never used
     * to infer `hasMore`.
     *
     * The repository derives the binding fingerprint from the arguments it really
     * executed (see `LocalPagingQueries.library`); a request whose fingerprint
     * names a different query fails with `StalePageToken`.
     */
    suspend fun getBookmarksPage(
        query: String? = null,
        tags: List<String>? = null,
        type: String? = null,
        request: PageRequest,
    ): Result<Page<Bookmark>>

    /**
     * Per-type row counts for the current keyword/tag scope (the type chip
     * itself is not applied, so every chip can show its own total).
     */
    suspend fun getBookmarkTypeCounts(query: String? = null, tags: List<String>? = null): Map<String, Int>

    /** Stored tag names, for the tag filter menu. */
    suspend fun getKnownTags(): List<String>

    /**
     * One stored bookmark by its id, or null when the row is gone.
     *
     * The Library needs the whole row (not the mapped item) to rewrite it: undo
     * restores the original timestamp/tags, and 更新收藏 moves the saved floor.
     */
    suspend fun getBookmark(id: String): Bookmark? = null

    /**
     * Parent topic of a comment, read from the local `Comment` cache.
     *
     * Floor bookmarks saved before the row kept `topicId` still name their post;
     * this is the only honest way to open them. A comment that is not cached
     * returns null and the row keeps its "cannot open" state instead of guessing
     * a thread id.
     */
    suspend fun resolveCommentTarget(sourceId: String, postId: String): BookmarkCommentTarget? = null

    /** Distinct names the user gave bookmarks, for the Library name chips. */
    suspend fun getBookmarkNames(): List<String> = emptyList()

    /** Bookmarks whose local reminder is due at [nowMs]. */
    suspend fun countDueReminders(nowMs: Long): Int = 0
}

/** Parent topic (and floor when known) of a comment bookmark. */
data class BookmarkCommentTarget(
    val topicId: String,
    val floor: Long? = null,
)

/** One bookmark page plus the matching total. */
data class BookmarkPage(
    val items: List<Bookmark> = emptyList(),
    val total: Int = 0,
)
