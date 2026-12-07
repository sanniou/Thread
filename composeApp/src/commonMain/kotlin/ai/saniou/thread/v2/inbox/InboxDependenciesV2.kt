package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow

/**
 * One local read that still has to reach a source server.
 *
 * [notificationId] is the server's notification id when one row failed, and null
 * when the failed call was the source's mark-all. The local row stays read either
 * way: this record is what makes the page say the server was not updated and
 * offer a retry of exactly that call.
 */
@Immutable
data class InboxServerReadFailureV2(
    val sourceId: String,
    val sourceName: String,
    val message: String,
    val notificationId: String? = null,
)

/** Typed failure raised after the local write succeeded but the source connector failed. */
class InboxServerReadException(
    val failures: List<InboxServerReadFailureV2>,
    cause: Throwable? = null,
) : Exception(
    failures.joinToString("；") { "${it.sourceName}: ${it.message}" },
    cause,
)

/**
 * The source announcement (`GetNoticeUseCase`) as the inbox banner renders it.
 *
 * `enabled` and `read` are the repository's own flags; the banner is hidden when
 * either says there is nothing to announce. There is no invented action: the NMB
 * notice payload is text only, so the acknowledgement is what "action" means here.
 */
@Immutable
data class InboxNoticeV2(
    val id: String,
    val content: String,
    val timeLabel: String,
    val enabled: Boolean,
    val read: Boolean,
)

/** Narrow port onto the real notice use cases; null hides the banner in tests/previews. */
interface InboxNoticePortV2 {
    fun observe(): Flow<InboxNoticeV2?>

    suspend fun markRead(id: String): Result<Unit>
}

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

    /**
     * Local write first, then the source's [ai.saniou.thread.domain.source.NotificationConnector]
     * when that source advertises notifications. A connector failure is thrown as
     * [InboxServerReadException] after the local row was written, so the caller can
     * keep the row read and show the server failure inline.
     */
    suspend fun markRead(id: String, sourceId: String): Result<Unit>

    /**
     * Per-source all-read: the local filter is marked source by source and each
     * advertising source is asked to mark its own notifications read. The set of
     * sources comes from [InboxPagingRepository.getUnreadSourceIds], never from a
     * single global connector guess.
     */
    suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit>

    /** Retries only the server half of a read that already reached the local database. */
    suspend fun retryServerRead(failure: InboxServerReadFailureV2): Result<Unit> =
        Result.failure(UnsupportedOperationException("server read retry is not available"))

    suspend fun delete(id: String): Result<Unit>

    /** Undo of a delete: re-creates the row from its original repository event. */
    suspend fun restore(event: InboxEvent): Result<Unit>

    /** Every catalog source with its stored mute flag, for the mute sheet. */
    suspend fun muteSources(): Result<List<InboxMuteSourceV2>>
    suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit>

    /** Navigation is a host concern; the page only reports the row. */
    fun openItem(item: InboxItemV2) = Unit

    /**
     * Copies the event's stored canonical link; the host owns the clipboard.
     *
     * A `Result` on purpose: the page cannot know whether the clipboard accepted the
     * text, and an unconditional 「已复制链接」 is a silent lie. The default fails.
     */
    fun copyText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /** Server-notification sync; null when this graph has none, and then the UI hides it. */
    val sync: InboxSyncPortV2? get() = null

    /** Source announcement banner; null hides it in a graph without the notice use cases. */
    val notice: InboxNoticePortV2? get() = null
}
