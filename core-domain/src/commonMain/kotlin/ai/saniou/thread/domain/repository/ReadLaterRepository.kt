package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import kotlinx.coroutines.flow.Flow

/**
 * "稍后读" (read-later) storage.
 *
 * Local-first and source-agnostic: a row points at a topic, a comment or a reader
 * article by `(sourceId, sourceType, targetId)` and never fetches the content.
 * Saving the same target twice updates the existing row's title/excerpt/time
 * instead of adding a second one.
 *
 * The paged read is keyset on `(createdAt DESC, id ASC)`; [getPage] takes an opaque
 * [PageRequest] whose token is the previous page's position, and its fingerprint
 * covers nothing but the surface (there is no filter yet), so a token cannot leak
 * into a different query.
 */
interface ReadLaterRepository {
    /** Idempotent save; returns the stored row. */
    suspend fun add(item: ReadLaterItem): Result<ReadLaterItem>

    /** Removes one row by id. Removing a missing row is not an error. */
    suspend fun remove(id: String): Result<Unit>

    /** Emits whether the given target is currently saved; updates on every write. */
    fun isSaved(sourceId: String, sourceType: String, targetId: String): Flow<Boolean>

    /** Row count, for the Library tab badge and the empty state. */
    fun observeCount(): Flow<Long>

    /** Newest `createdAt` first, keyset-paged. */
    suspend fun getPage(request: PageRequest): Result<Page<ReadLaterItem>>

    suspend fun clear(): Result<Unit>
}
