package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import kotlinx.coroutines.flow.Flow

/**
 * The narrow port the Inbox page needs. The production adapter combines
 * [ai.saniou.thread.domain.repository.InboxRepository.observeRecent] with the
 * source catalog; previews and tests supply fakes.
 */
interface InboxDependenciesV2 {
    /** Bounded recent rows, already mapped to presentation form. */
    fun observe(limit: Int = 50): Flow<List<InboxItemV2>>

    suspend fun markRead(id: String): Result<Unit>
    suspend fun markAllRead(): Result<Unit>
    suspend fun delete(id: String): Result<Unit>

    /** Undo of a delete: re-creates the row from its original repository event. */
    suspend fun restore(event: InboxEvent): Result<Unit>

    /** Navigation is a host concern; the page only reports the row. */
    fun openItem(item: InboxItemV2) = Unit
}
