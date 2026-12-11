package ai.saniou.thread.data.repository

import ai.saniou.thread.data.paging.LocalKeysetCursor
import ai.saniou.thread.data.paging.LocalKeysetTokens
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.ReadLater
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.ReadLaterRepository
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Instant

/**
 * 「稍后读」 over the local SQLDelight `ReadLater` table.
 *
 * The read is a keyset walk on `createdAt DESC, id ASC`: the token is the
 * `(createdAt, id)` position of the last row of the previous page, and one extra
 * row is fetched to prove that another page really exists. The count is a separate
 * query, never inferred from the page size.
 */
class ReadLaterRepositoryImpl(
    private val db: Database,
) : ReadLaterRepository {

    override suspend fun add(item: ReadLaterItem): Result<ReadLaterItem> =
        withContext(Dispatchers.Default) {
            runCatching {
                db.readLaterQueries.insert(
                    id = item.id,
                    sourceId = item.sourceId,
                    sourceType = item.sourceType,
                    targetId = item.targetId,
                    title = item.title,
                    excerpt = item.excerpt,
                    url = item.url,
                    createdAt = item.createdAt.toEpochMilliseconds(),
                )
                // Re-read so the caller sees exactly what the store holds (the write
                // is `INSERT OR REPLACE`, which is the row of record).
                db.readLaterQueries.getById(item.id).executeAsOne().toDomain()
            }
        }

    override suspend fun remove(id: String): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(id.isNotBlank()) { "Read-later id must not be blank" }
            db.readLaterQueries.deleteById(id)
        }.map { }
    }

    override fun isSaved(
        sourceId: String,
        sourceType: String,
        targetId: String,
    ): Flow<Boolean> {
        val id = ReadLaterItem.idOf(sourceId, sourceType, targetId)
        return db.readLaterQueries.getById(id)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { it.isNotEmpty() }
    }

    override fun observeCount(): Flow<Long> = db.readLaterQueries.count()
        .asFlow()
        .mapToList(Dispatchers.Default)
        .map { it.firstOrNull() ?: 0L }

    override suspend fun getPage(request: PageRequest): Result<Page<ReadLaterItem>> =
        withContext(Dispatchers.Default) {
            runCatching {
                val tokens = LocalKeysetTokens(
                    surface = PagingSurfaces.READ_LATER,
                    query = LocalPagingQueries.readLater(),
                )
                val cursor = tokens.cursorOf(request)
                val rows = db.readLaterQueries.keysetAll(
                    cursorCreatedAt = cursor?.sortKeys?.firstOrNull(),
                    cursorId = cursor?.id,
                    limit = request.limit.toLong() + 1,
                ).executeAsList()

                val pageRows = rows.take(request.limit)
                val next = if (rows.size > request.limit && pageRows.isNotEmpty()) {
                    tokens.encode(pageRows.last().toKeysetCursor())
                } else {
                    null
                }
                tokens.page(
                    items = pageRows.map { it.toDomain() },
                    nextToken = next,
                    totalItems = db.readLaterQueries.count().executeAsOne(),
                )
            }
        }

    override suspend fun clear(): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching { db.readLaterQueries.clearAll() }.map { }
    }

    private fun ReadLater.toKeysetCursor(): LocalKeysetCursor =
        LocalKeysetCursor(sortKeys = listOf(createdAt), id = id)

    private fun ReadLater.toDomain(): ReadLaterItem = ReadLaterItem(
        id = id,
        sourceId = sourceId,
        sourceType = sourceType,
        targetId = targetId,
        title = title,
        excerpt = excerpt,
        url = url,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
    )
}
