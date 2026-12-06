package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import kotlinx.coroutines.flow.Flow

/**
 * Paged inbox reads for the Thread 2.0 Inbox surface.
 *
 * This is deliberately narrower than [InboxRepository]: a page is one explicit
 * SQL read with the matching row count, so the caller never wraps a bounded
 * "recent 50" list in a paging gesture. The legacy `LIMIT/OFFSET` read is kept
 * for the old UI; the v2 page uses the keyset [Page] read. Every filter is
 * applied by the inbox SQL (`unreadOnly`, `kind`, `sourceId`, `query`,
 * `includeMuted`), and the mute preference is a real repository write, not a
 * client-side row filter.
 */
interface InboxPagingRepository {
    /**
     * One page ordered by priority then `occurredAt` (newest first) with `id` as
     * the tie-break, so offsets are stable for equal timestamps.
     */
    suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int): InboxPage

    /**
     * One keyset page for the v2 Inbox.
     *
     * The order is the existing stable order (`priority DESC, occurredAt DESC,
     * id ASC`) and the token is the last row's position in it, so an event that
     * arrives or is deleted between two reads cannot shift the next page. The
     * repository reads `request.limit + 1` rows so [Page.next] is only produced
     * when another row exists; [Page.totalItems] is the filter's own count.
     *
     * A request whose fingerprint (`LocalPagingQueries.inbox`) describes another
     * filter fails with `StalePageToken`.
     */
    suspend fun getInboxPage(filter: InboxFilter, request: PageRequest): Result<Page<InboxEvent>>

    /** Database counts for the filter chips; muted rows are excluded. */
    suspend fun getInboxFilterCounts(): InboxFilterCounts

    /**
     * Source ids that still have an unread row under [filter].
     *
     * This is the real per-source set behind "全部已读": the v2 adapter marks each
     * source locally and then asks that source's `NotificationConnector`, so a
     * source without unread rows is never contacted and no global mark-all is
     * guessed from one connector.
     */
    suspend fun getUnreadSourceIds(filter: InboxFilter): List<String>

    /**
     * Source ids whose inbox preference is muted. A source with no preference row
     * is absent, which the UI reads as "not muted".
     */
    fun observeMutedSourceIds(): Flow<Set<String>>

    /** One stored event, used by the detail sheet; null when it was deleted. */
    suspend fun getInboxEvent(id: String): InboxEvent?
}
