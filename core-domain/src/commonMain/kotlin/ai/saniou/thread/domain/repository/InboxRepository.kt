package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxSummary
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

interface InboxRepository {
    fun getInbox(filter: InboxFilter = InboxFilter()): Flow<PagingData<InboxEvent>>

    fun observeSummary(): Flow<InboxSummary>
    suspend fun upsert(event: InboxEvent)

    /**
     * Upsert one row written by a server sync (`NotificationConnector`, ...).
     *
     * The policy is narrower than [upsert]: local state wins where the server cannot
     * describe it. An existing row keeps its read state unless it is still unread and
     * the server reports it read (the server never moves a read row back to unread),
     * and an existing muted row is never unmuted. Everything else (kind, title,
     * summary, reference, occurrence time, actor, priority) is refreshed, so repeated
     * runs over the same page are idempotent.
     */
    suspend fun upsertSynced(event: InboxEvent) {
        upsert(event)
    }
    suspend fun markRead(id: String, read: Boolean = true)
    suspend fun markAllRead(filter: InboxFilter = InboxFilter())
    suspend fun setSourceMuted(sourceId: String, muted: Boolean)
    suspend fun delete(id: String)

    /**
     * One stored event, or null when it does not exist.
     *
     * The sync uses this single-row read to carry a row's local read state across a
     * re-classification (`TiebaInboxSync` agree: SYSTEM → LIKE). A store that cannot
     * answer returns null, and the writer then starts from the server's own state
     * instead of inventing a read flag.
     */
    suspend fun getInboxEvent(id: String): InboxEvent? = null
}
