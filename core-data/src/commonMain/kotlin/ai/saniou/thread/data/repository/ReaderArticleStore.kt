package ai.saniou.thread.data.repository

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.data.paging.LocalKeysetCursor
import ai.saniou.thread.data.paging.LocalKeysetTokens
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.threadPagingConfig
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Article reads, read/bookmark marks and the two article page shapes used by
 * [ReaderRepositoryImpl].
 *
 * Split out because the repository also owns feed sources and refresh jobs; the
 * article table access is one cohesive unit and would otherwise push the
 * repository file past a reviewable size.
 *
 * Two page shapes coexist on purpose:
 * - [offsetPage] is the legacy `LIMIT/OFFSET` read the old UI still collects;
 * - [keysetPage] is the v2 read: the token is the `(publishDate, id)` position of
 *   the previous page's last row, so a refresh that inserts or removes an
 *   article between two reads cannot skip a surviving row. It reads `limit + 1`
 *   rows, so a next token only exists when another row really does, and keeps
 *   `totalItems` (the filter's own count) separate from the page items.
 */
internal class ReaderArticleStore(private val db: Database) {

    fun pagingSource(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> = Pager(
        config = threadPagingConfig(),
        pagingSourceFactory = {
            QueryPagingSource(
                countQuery = db.articleQueries.countArticles(
                    feedSourceId = feedSourceId,
                    query = query,
                    isRead = isRead?.let { if (it) 1L else 0L },
                    isBookmarked = isBookmarked?.let { if (it) 1L else 0L },
                ),
                transacter = db.articleQueries,
                context = ioDispatcher,
                queryProvider = { limit, offset ->
                    db.articleQueries.getArticlesPaging(
                        feedSourceId = feedSourceId,
                        query = query,
                        isRead = isRead?.let { if (it) 1L else 0L },
                        isBookmarked = isBookmarked?.let { if (it) 1L else 0L },
                        limit = limit,
                        offset = offset,
                    )
                },
            )
        },
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            article(
                id = entity.id,
                feedSourceId = entity.feedSourceId,
                title = entity.title,
                description = entity.description,
                content = entity.content,
                link = entity.link,
                author = entity.author,
                publishDate = entity.publishDate,
                isRead = entity.isRead,
                isBookmarked = entity.isBookmarked,
                imageUrl = entity.imageUrl,
                rawContent = entity.rawContent,
            )
        }
    }

    suspend fun getArticle(id: String): Article? = withContext(ioDispatcher) {
        db.articleQueries.getArticleById(id).executeAsOneOrNull()?.let { entity ->
            article(
                id = entity.id,
                feedSourceId = entity.feedSourceId,
                title = entity.title,
                description = entity.description,
                content = entity.content,
                link = entity.link,
                author = entity.author,
                publishDate = entity.publishDate,
                isRead = entity.isRead,
                isBookmarked = entity.isBookmarked,
                imageUrl = entity.imageUrl,
                rawContent = entity.rawContent,
            )
        }
    }

    suspend fun markAsRead(id: String, isRead: Boolean) {
        withContext(ioDispatcher) {
            val article = db.articleQueries.getArticleById(id).executeAsOneOrNull() ?: return@withContext
            val state = db.articleQueries.getArticleUserState(id).executeAsOneOrNull()
            val bookmarked = state?.isBookmarked ?: article.isBookmarked
            db.transaction {
                db.articleQueries.markArticleAsRead(if (isRead) 1L else 0L, id)
                db.articleQueries.upsertArticleUserState(
                    articleId = id,
                    isRead = if (isRead) 1L else 0L,
                    isBookmarked = bookmarked,
                    updatedAt = Clock.System.now().toEpochMilliseconds(),
                )
            }
        }
    }

    suspend fun markAsBookmarked(id: String, isBookmarked: Boolean) {
        withContext(ioDispatcher) {
            val article = db.articleQueries.getArticleById(id).executeAsOneOrNull() ?: return@withContext
            val state = db.articleQueries.getArticleUserState(id).executeAsOneOrNull()
            val read = state?.isRead ?: article.isRead
            db.transaction {
                db.articleQueries.markArticleAsBookmarked(if (isBookmarked) 1L else 0L, id)
                db.articleQueries.upsertArticleUserState(
                    articleId = id,
                    isRead = read,
                    isBookmarked = if (isBookmarked) 1L else 0L,
                    updatedAt = Clock.System.now().toEpochMilliseconds(),
                )
            }
        }
    }

    fun counts(feedSourceId: String): Flow<Pair<Int, Int>> {
        val totalFlow = db.articleQueries.countTotalArticlesByFeedSource(feedSourceId)
            .asFlow()
            .mapToOne(ioDispatcher)
            .map { it.toInt() }

        val unreadFlow = db.articleQueries.countUnreadArticlesByFeedSource(feedSourceId)
            .asFlow()
            .mapToOne(ioDispatcher)
            .map { it.toInt() }

        return combine(totalFlow, unreadFlow) { total, unread ->
            total to unread
        }
    }

    suspend fun recent(limit: Long, offset: Long): List<ArticleWithSource> {
        require(limit > 0) { "limit must be positive" }
        require(offset >= 0) { "offset must not be negative" }
        return withContext(ioDispatcher) {
            db.articleQueries.getRecentArticlesWithSource(limit, offset).executeAsList().map { row ->
                articleWithSource(
                    id = row.id,
                    feedSourceId = row.feedSourceId,
                    title = row.title,
                    description = row.description,
                    content = row.content,
                    link = row.link,
                    author = row.author,
                    publishDate = row.publishDate,
                    isRead = row.isRead,
                    isBookmarked = row.isBookmarked,
                    imageUrl = row.imageUrl,
                    rawContent = row.rawContent,
                    sourceName = row.sourceName,
                    sourceIconUrl = row.sourceIconUrl,
                )
            }
        }
    }

    suspend fun offsetPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage {
        require(limit > 0) { "limit must be positive" }
        require(offset >= 0) { "offset must not be negative" }
        return withContext(ioDispatcher) {
            val readFlag = isRead?.let { if (it) 1L else 0L }
            val bookmarkedFlag = isBookmarked?.let { if (it) 1L else 0L }
            val total = db.articleQueries.countArticles(
                feedSourceId = feedSourceId,
                query = query,
                isRead = readFlag,
                isBookmarked = bookmarkedFlag,
            ).executeAsOne().toInt()
            val rows = db.articleQueries.getArticlesPageWithSource(
                feedSourceId = feedSourceId,
                query = query,
                isRead = readFlag,
                isBookmarked = bookmarkedFlag,
                limit = limit.toLong(),
                offset = offset,
            ).executeAsList()
            ArticlePage(
                items = rows.map { row ->
                    articleWithSource(
                        id = row.id,
                        feedSourceId = row.feedSourceId,
                        title = row.title,
                        description = row.description,
                        content = row.content,
                        link = row.link,
                        author = row.author,
                        publishDate = row.publishDate,
                        isRead = row.isRead,
                        isBookmarked = row.isBookmarked,
                        imageUrl = row.imageUrl,
                        rawContent = row.rawContent,
                        sourceName = row.sourceName,
                        sourceIconUrl = row.sourceIconUrl,
                    )
                },
                totalCount = total,
            )
        }
    }

    suspend fun keysetPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        request: PageRequest,
    ): Result<Page<ArticleWithSource>> {
        require(request.limit > 0) { "limit must be positive" }
        return withContext(ioDispatcher) {
            runCatching {
                val readFlag = isRead?.let { if (it) 1L else 0L }
                val bookmarkedFlag = isBookmarked?.let { if (it) 1L else 0L }
                val tokens = LocalKeysetTokens(
                    surface = PagingSurfaces.READER,
                    query = LocalPagingQueries.reader(
                        feedSourceId = feedSourceId,
                        query = query,
                        isRead = isRead,
                        isBookmarked = isBookmarked,
                    ),
                )
                val cursor = tokens.cursorOf(request)
                val rows = db.articleQueries.getArticlesPageWithSourceKeyset(
                    feedSourceId = feedSourceId,
                    query = query,
                    isRead = readFlag,
                    isBookmarked = bookmarkedFlag,
                    cursorSortKey = cursor?.sortKeys?.firstOrNull(),
                    cursorId = cursor?.id,
                    limit = (request.limit + 1).toLong(),
                ).executeAsList()
                val pageRows = rows.take(request.limit)
                val next = if (rows.size > request.limit) {
                    val last = pageRows.last()
                    tokens.encode(LocalKeysetCursor(last.publishDate, last.id))
                } else {
                    null
                }
                tokens.page(
                    items = pageRows.map { row ->
                        articleWithSource(
                            id = row.id,
                            feedSourceId = row.feedSourceId,
                            title = row.title,
                            description = row.description,
                            content = row.content,
                            link = row.link,
                            author = row.author,
                            publishDate = row.publishDate,
                            isRead = row.isRead,
                            isBookmarked = row.isBookmarked,
                            imageUrl = row.imageUrl,
                            rawContent = row.rawContent,
                            sourceName = row.sourceName,
                            sourceIconUrl = row.sourceIconUrl,
                        )
                    },
                    nextToken = next,
                    totalItems = db.articleQueries.countArticles(
                        feedSourceId = feedSourceId,
                        query = query,
                        isRead = readFlag,
                        isBookmarked = bookmarkedFlag,
                    ).executeAsOne(),
                )
            }
        }
    }

    suspend fun filterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = withContext(ioDispatcher) {
        fun count(isRead: Long?, isBookmarked: Long?): Int = db.articleQueries.countArticles(
            feedSourceId = feedSourceId,
            query = query,
            isRead = isRead,
            isBookmarked = isBookmarked,
        ).executeAsOne().toInt()

        ArticleFilterCounts(
            all = count(null, null),
            unread = count(0L, null),
            bookmarked = count(null, 1L),
        )
    }

    private fun article(
        id: String,
        feedSourceId: String,
        title: String,
        description: String,
        content: String,
        link: String,
        author: String?,
        publishDate: Long,
        isRead: Long,
        isBookmarked: Long,
        imageUrl: String?,
        rawContent: String?,
    ): Article = Article(
        id = id,
        feedSourceId = feedSourceId,
        title = title,
        description = description,
        content = content,
        link = link,
        author = author,
        publishDate = Instant.fromEpochMilliseconds(publishDate),
        isRead = isRead == 1L,
        isBookmarked = isBookmarked == 1L,
        imageUrl = imageUrl,
        rawContent = rawContent,
    )

    /**
     * Shared row mapping for the joined article reads; the offset and keyset
     * queries generate distinct row classes with identical columns.
     */
    private fun articleWithSource(
        id: String,
        feedSourceId: String,
        title: String,
        description: String,
        content: String,
        link: String,
        author: String?,
        publishDate: Long,
        isRead: Long,
        isBookmarked: Long,
        imageUrl: String?,
        rawContent: String?,
        sourceName: String,
        sourceIconUrl: String?,
    ): ArticleWithSource = ArticleWithSource(
        article = article(
            id = id,
            feedSourceId = feedSourceId,
            title = title,
            description = description,
            content = content,
            link = link,
            author = author,
            publishDate = publishDate,
            isRead = isRead,
            isBookmarked = isBookmarked,
            imageUrl = imageUrl,
            rawContent = rawContent,
        ),
        sourceName = sourceName,
        sourceIconUrl = sourceIconUrl,
    )
}
