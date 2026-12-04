package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One keyset page plus the counts for the filter chips.
 *
 * [hasMore] and [nextToken] are what the repository proved with an extra row;
 * [totalCount] is the same filter's count query and is never divided by a page
 * size to infer "more".
 */
@Immutable
data class InboxPageDataV2(
    val items: List<InboxItemV2>,
    val totalCount: Int,
    val counts: InboxFilterCounts,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
)

/**
 * Real state of the server-notification sync behind the inbox, or null in a graph
 * that has no sync loop (then the page shows no status line and no refresh button).
 */
@Immutable
data class InboxSyncStatusV2(
    val running: Boolean = false,
    /** Relative label of the last run without failures; null when none succeeded yet. */
    val lastSuccessLabel: String? = null,
    /** Real error text of the last run that had a failing source. */
    val failureMessage: String? = null,
    /** Events written by the last run (insert or update; the upsert is idempotent). */
    val upserted: Int = 0,
) {
    val statusLabel: String
        get() = when {
            running -> "正在同步…"
            failureMessage != null -> "同步失败：$failureMessage"
            lastSuccessLabel != null -> "上次同步 $lastSuccessLabel"
            else -> "尚未同步"
        }
}

/**
 * Narrow port onto the shared notification sync: the live status and the manual
 * refresh. The loop itself is owned by the app root, not by this page.
 */
interface InboxSyncPortV2 {
    val status: kotlinx.coroutines.flow.Flow<InboxSyncStatusV2>

    /** Runs one real sync pass and returns its report; failures come back in the report. */
    suspend fun syncNow(): Result<Unit>
}

/**
 * The narrow port the Inbox page needs.
 *
 * Paging is one keyset read ([loadPage]) anchored on the previous page's opaque
 * token; the production adapter maps the chip to a real repository filter and
 * returns the repository's own counts. A stale token reaches the store as
 * `StalePageToken`, which restarts the filter instead of reusing it.
 * Mute writes go through [setSourceMuted], which flips the source preference and
 * the stored rows, so the inbox query itself starts excluding them.
 */
interface InboxDependenciesV2 {
    suspend fun loadPage(
        filter: InboxFilterKindV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<InboxPageDataV2>

    suspend fun counts(): Result<InboxFilterCounts>

    suspend fun markRead(id: String): Result<Unit>
    suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit>
    suspend fun delete(id: String): Result<Unit>

    /** Undo of a delete: re-creates the row from its original repository event. */
    suspend fun restore(event: InboxEvent): Result<Unit>

    /** Every catalog source with its stored mute flag, for the mute sheet. */
    suspend fun muteSources(): Result<List<InboxMuteSourceV2>>
    suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit>

    /** Navigation is a host concern; the page only reports the row. */
    fun openItem(item: InboxItemV2) = Unit

    /** Copies the event's stored canonical link; the host owns the clipboard. */
    fun copyText(text: String) = Unit

    /** Server-notification sync; null when this graph has none, and then the UI hides it. */
    val sync: InboxSyncPortV2? get() = null
}
