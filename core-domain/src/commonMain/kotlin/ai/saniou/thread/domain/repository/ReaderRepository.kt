package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

interface ReaderRepository {
    // Feed Sources
    fun getAllFeedSources(): Flow<List<FeedSource>>
    suspend fun getFeedSource(id: String): FeedSource?
    suspend fun addFeedSource(feedSource: FeedSource)
    suspend fun updateFeedSource(feedSource: FeedSource)
    suspend fun deleteFeedSource(id: String)

    // Articles
    fun getArticlesPaging(
        feedSourceId: String? = null,
        query: String = "",
        isRead: Boolean? = null,
        isBookmarked: Boolean? = null
    ): Flow<PagingData<Article>>
    suspend fun getArticle(id: String): Article?
    suspend fun markArticleAsRead(id: String, isRead: Boolean)
    suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean)
    fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>>
    /**
     * The unfiltered recent window used by the aggregate timeline. New code that
     * needs source/unread/bookmarked/search filtering should use [getArticlesPage].
     */
    suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource>

    /**
     * One filtered, offset-based page straight from the article table.
     *
     * `query` matches title/content, the same rule `countArticles` uses, so the
     * returned [ArticlePage.totalCount] always describes the same result set.
     */
    suspend fun getArticlesPage(
        feedSourceId: String? = null,
        query: String = "",
        isRead: Boolean? = null,
        isBookmarked: Boolean? = null,
        limit: Int,
        offset: Long,
    ): ArticlePage

    /**
     * One filtered keyset page for the v2 Reader, joined with its source name.
     *
     * The order matches [getArticlesPage] (`publishDate DESC, id ASC`); the token
     * in [request] is the last row's position, so a refresh that inserts or
     * removes an article between two reads cannot skip a surviving row. The
     * repository reads `request.limit + 1` rows and returns [Page.next] only when
     * another row exists; [Page.totalItems] is the same filter's count query.
     *
     * Items carry `ArticleWithSource` (not bare `Article`) because the Reader
     * rows show the feed source name; the join is the same one
     * [getArticlesPage] already performs.
     *
     * A request whose fingerprint (`LocalPagingQueries.reader`) describes another
     * query fails with `StalePageToken`.
     */
    suspend fun getArticlesPage(
        feedSourceId: String? = null,
        query: String = "",
        isRead: Boolean? = null,
        isBookmarked: Boolean? = null,
        request: PageRequest,
    ): Result<Page<ArticleWithSource>>

    /** Counts for All/Unread/Bookmarked under the same source + search scope. */
    suspend fun getArticleFilterCounts(
        feedSourceId: String? = null,
        query: String = "",
    ): ArticleFilterCounts

    // Sync/Refresh
    suspend fun refreshAllFeeds(): ReaderRefreshReport
    suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean = true): Result<Unit>
    suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String>
    suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport>
}
