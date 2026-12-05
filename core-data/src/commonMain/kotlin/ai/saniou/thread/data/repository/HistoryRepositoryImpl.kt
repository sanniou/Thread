package ai.saniou.thread.data.repository

import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.paging.LocalKeysetCursor
import ai.saniou.thread.data.paging.LocalKeysetTokens
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.source.nmb.remote.dto.toDomain
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.source.SourceCatalog
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

class HistoryRepositoryImpl(
    private val db: Database,
    private val sourceCatalog: SourceCatalog,
) : HistoryRepository {

    override fun getHistory(typeFilter: String?): Flow<PagingData<HistoryItem>> {
        return Pager(
            config = threadPagingConfig(),
            pagingSourceFactory = {
                if (typeFilter != null) {
                    QueryPagingSource(
                        transacter = db.historyQueries,
                        context = Dispatchers.Default,
                        countQuery = db.historyQueries.countHistoryByType(typeFilter),
                        queryProvider = { limit, offset ->
                            db.historyQueries.getHistoryIdsByType(typeFilter, limit, offset)
                        }
                    )
                } else {
                    QueryPagingSource(
                        transacter = db.historyQueries,
                        context = Dispatchers.Default,
                        countQuery = db.historyQueries.countAllHistory(),
                        queryProvider = db.historyQueries::getAllHistoryIds
                    )
                }
            }
        ).flow.map { pagingData ->
            pagingData.map { history ->
                mapHistoryRow(history)
                    ?: throw IllegalStateException(
                        "History target missing: ${history.type}/${history.itemId}",
                    )
            }
        }
    }

    /**
     * Bounded recent read: one SQL query, newest `accessTime` first. Rows whose
     * topic/article was deleted since the history entry was written are skipped
     * instead of failing the whole Home section.
     */
    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> {
        if (limit <= 0) return flowOf(emptyList())
        return db.historyQueries.getRecentHistory(limit.toLong())
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows -> rows.mapNotNull(::mapHistoryRow) }
    }

    /**
     * One keyset page of the persisted history.
     *
     * The cursor is the `(accessTime, id)` position of the previous page's last
     * row, and the SQL predicate is the strict "after" position in the same
     * `accessTime DESC, id ASC` order. One extra row is read so `next` only exists
     * when another row really does; the row count comes from the separate count
     * query and is reported as `totalItems`.
     *
     * Rows whose target was deleted are skipped (they are not history the user can
     * open any more) but they still occupy a slot in the page, exactly like
     * [observeRecent] skips them instead of failing the read.
     */
    override suspend fun getHistoryPage(
        typeFilter: String?,
        request: PageRequest,
    ): Result<Page<HistoryItem>> = withContext(Dispatchers.Default) {
        runCatching {
            val type = typeFilter?.takeIf { it.isNotBlank() }
            val tokens = LocalKeysetTokens(
                surface = PagingSurfaces.HISTORY,
                query = LocalPagingQueries.history(type),
            )
            val cursor = tokens.cursorOf(request)
            val cursorAccessTime = cursor?.sortKeys?.firstOrNull()
            // The token carries the row id as a string (a keyset cursor needs a
            // non-blank id); the History table's id column is INTEGER, so it is
            // parsed back here. A non-numeric id cannot name a History row, and
            // treating it as "no cursor" would silently restart the walk.
            val cursorId = cursor?.id?.toLongOrNull()
            val limit = request.limit.toLong()

            val rows = if (type != null) {
                db.historyQueries.keysetByType(
                    type = type,
                    cursorAccessTime = cursorAccessTime,
                    cursorId = cursorId,
                    limit = limit + 1,
                ).executeAsList()
            } else {
                db.historyQueries.keysetAll(
                    type = null,
                    cursorAccessTime = cursorAccessTime,
                    cursorId = cursorId,
                    limit = limit + 1,
                ).executeAsList()
            }

            val pageRows = rows.take(request.limit)
            // The token must name a real row that was read, even when that row's
            // target no longer exists: it is a position, not a displayed item.
            val next = if (rows.size > request.limit && pageRows.isNotEmpty()) {
                tokens.encode(pageRows.last().toKeysetCursor())
            } else {
                null
            }
            tokens.page(
                items = pageRows.mapNotNull(::mapHistoryRow),
                nextToken = next,
                totalItems = countHistory(type),
            )
        }
    }

    /**
     * Deletes exactly one history row by its row id.
     *
     * A non-positive id is rejected instead of matching `id = 0`: the row id is
     * only ever populated by a store read, and a fabricated id must not delete an
     * unrelated row.
     */
    override suspend fun removeFromHistory(historyId: Long): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                require(historyId > 0) { "History row id must be positive, was $historyId" }
                db.historyQueries.deleteHistoryById(historyId)
            }.map { }
        }

    private fun countHistory(type: String?): Long = if (type != null) {
        db.historyQueries.countHistoryByType(type).executeAsOne()
    } else {
        db.historyQueries.countAllHistory().executeAsOne()
    }

    private fun ai.saniou.thread.db.table.History.toKeysetCursor(): LocalKeysetCursor =
        LocalKeysetCursor(sortKeys = listOf(accessTime), id = id.toString())

    private fun mapHistoryRow(history: ai.saniou.thread.db.table.History): HistoryItem? {
        val accessTime = Instant.fromEpochMilliseconds(history.accessTime)
        return when (history.type) {
            "post" -> {
                // Fetch Topic details (原 Post)
                val post = db.topicQueries.getTopic(history.sourceId, history.itemId)
                    .executeAsOneOrNull()?.let { entity ->
                        // 需要传入 imageQueries
                        entity.toDomain(db.commentQueries, db.imageQueries, db.topicTagQueries)
                            .copy(
                                sourceUrl = sourceCatalog.source(history.sourceId)
                                    ?.topicUrl(history.itemId)
                                    .orEmpty(),
                            )
                    }
                post?.let { HistoryPost(it, accessTime, historyId = history.id) }
            }

            "article" -> {
                val article = db.articleQueries.getArticleById(history.itemId)
                    .executeAsOneOrNull()?.toDomain()
                article?.let {
                    val sourceName = db.feedSourceQueries.getFeedSourceById(it.feedSourceId)
                        .executeAsOneOrNull()?.name ?: it.feedSourceId
                    HistoryArticle(it, sourceName, accessTime, historyId = history.id)
                }
            }

            else -> null
        }
    }

    override suspend fun addToHistory(item: HistoryItem) {
        withContext(Dispatchers.Default) {
            val now = Clock.System.now().toEpochMilliseconds()
            when (item) {
                is HistoryPost -> {
                    db.historyQueries.insertHistory(
                        type = "post",
                        itemId = item.post.id,
                        sourceId = item.post.sourceId,
                        accessTime = now
                    )
                }

                is HistoryArticle -> {
                    db.historyQueries.insertHistory(
                        type = "article",
                        itemId = item.article.id,
                        sourceId = item.article.feedSourceId, // Use feedSourceId as sourceId for articles
                        accessTime = now
                    )
                }
            }
        }
    }

    override suspend fun clearHistory() {
        withContext(Dispatchers.Default) {
            db.historyQueries.clearHistory()
        }
    }
}
