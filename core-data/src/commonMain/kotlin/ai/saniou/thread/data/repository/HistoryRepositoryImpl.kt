package ai.saniou.thread.data.repository

import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.source.nmb.remote.dto.toDomain
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.Source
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
                post?.let { HistoryPost(it, accessTime) }
            }

            "article" -> {
                val article = db.articleQueries.getArticleById(history.itemId)
                    .executeAsOneOrNull()?.toDomain()
                article?.let {
                    val sourceName = db.feedSourceQueries.getFeedSourceById(it.feedSourceId)
                        .executeAsOneOrNull()?.name ?: it.feedSourceId
                    HistoryArticle(it, sourceName, accessTime)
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
