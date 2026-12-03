package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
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
