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

    /**
     * Deletes several bookmarks, one write each.
     *
     * Returns the ids that could **not** be removed: a bulk delete that reported a
     * blanket success while one row survived would leave the list lying. The
     * default removes them one by one and reports every failure.
     */
    suspend fun removeMany(items: List<LibraryItemV2>): Result<BulkRemoveResultV2> {
        val failed = mutableListOf<String>()
        items.forEach { item ->
            remove(item).onFailure { failed += item.id }
        }
        return Result.success(BulkRemoveResultV2(failedIds = failed))
    }

    /** Undo of a bulk delete: re-inserts every stored bookmark that was removed. */
    suspend fun restoreMany(bookmarks: List<Bookmark>): Result<Unit> {
        bookmarks.forEach { restore(it).getOrThrow() }
        return Result.success(Unit)
    }

    /**
     * Persists the user's bookmark name and reminder.
     *
     * `null` clears the field. A source that keeps bookmarks server-side would need
     * a connector write; this port is the Library's own store, which is the row the
     * page lists.
     */
    suspend fun saveMeta(item: LibraryItemV2, name: String?, reminderAtMs: Long?): Result<Unit> =
        Result.failure(UnsupportedOperationException("该收藏不支持编辑名称/提醒"))

    /** Reminders whose time has passed, for the Library's due banner. */
    suspend fun dueReminderCount(): Int = 0

    /** Clears every due reminder in one write. */
    suspend fun clearDueReminders(): Result<Unit> =
        Result.failure(UnsupportedOperationException("该收藏不支持清除提醒"))

    /**
     * True only when a cloud subscription set exists for this host.
     *
     * Only NMB keeps a server-side subscription list; Tieba and RSS have none, and
     * the Library must not offer a sync button that cannot sync.
     */
    val syncAvailable: Boolean get() = false

    /** The subscription id the cloud set belongs to; null when none is configured. */
    suspend fun syncKey(): String? = null

    /** Uploads local-only subscriptions; the message names the real counts. */
    suspend fun syncPush(): Result<String> =
        Result.failure(UnsupportedOperationException("该来源没有云端订阅"))

    /** Pulls the cloud set (union only, never deleting local rows). */
    suspend fun syncPull(): Result<String> =
        Result.failure(UnsupportedOperationException("该来源没有云端订阅"))
}

/** Result of one bulk delete: the ids that survived. */
data class BulkRemoveResultV2(
    val failedIds: List<String> = emptyList(),
) {
    val allRemoved: Boolean get() = failedIds.isEmpty()
}
