package ai.saniou.thread.feature.articledetail

import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.content.ContentEdge
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.staticPagingData
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

// Mirrors ARTICLE_BOOKMARK_ACTION_TAG (feature-reader internal seam).
private const val BOOKMARK_ACTION_TAG = "article-bookmark-action"

private fun testArticle(
    id: String = "article-1",
    title: String = "Article title",
    content: String = "Article body",
): Article = Article(
    id = id,
    feedSourceId = "feed-1",
    title = title,
    description = "Article summary",
    content = content,
    link = "https://example.test/articles/$id",
    author = "Ada",
    publishDate = Instant.fromEpochSeconds(0),
)

private class FakeReaderRepository(
    private val article: Article? = testArticle(),
    private val failure: Throwable? = null,
) : ReaderRepository {
    private val bookmarkMarkLog = CopyOnWriteArrayList<Pair<String, Boolean>>()

    /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
    val markedBookmarks: List<Pair<String, Boolean>> get() = bookmarkMarkLog

    override fun getAllFeedSources(): Flow<List<FeedSource>> = flowOf(emptyList())

    override suspend fun getFeedSource(id: String): FeedSource? = FeedSource(
        id = id,
        name = "Test Feed",
        url = "https://example.test/feed",
        type = FeedType.RSS,
    )

    override suspend fun addFeedSource(feedSource: FeedSource) = Unit
    override suspend fun updateFeedSource(feedSource: FeedSource) = Unit
    override suspend fun deleteFeedSource(id: String) = Unit

    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> = staticPagingData(emptyList())

    override suspend fun getArticle(id: String): Article? {
        failure?.let { throw it }
        return article
    }

    override suspend fun markArticleAsRead(id: String, isRead: Boolean) = Unit

    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) {
        bookmarkMarkLog += id to isBookmarked
    }

    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> = flowOf(0 to 0)

    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> =
        emptyList()

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage = ArticlePage(emptyList(), 0)

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.paging.Page<ai.saniou.thread.domain.model.reader.ArticleWithSource>> =
        error("this smoke test only exercises the legacy offset page")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = ArticleFilterCounts()

    override suspend fun refreshAllFeeds(): ReaderRefreshReport = ReaderRefreshReport()

    override suspend fun refreshFeed(
        feedSourceId: String,
        forceRefresh: Boolean,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> =
        Result.success("")

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> = Result.failure(UnsupportedOperationException("not used"))
}

private class FakeBookmarkRepository : BookmarkRepository {
    private val addedLog = CopyOnWriteArrayList<Bookmark>()

    /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
    val added: List<Bookmark> get() = addedLog

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        object : PagingSource<Int, Bookmark>() {
            override fun getRefreshKey(state: PagingState<Int, Bookmark>): Int? = null
            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Bookmark> =
                LoadResult.Page(emptyList(), prevKey = null, nextKey = null)
        }

    override suspend fun addBookmark(bookmark: Bookmark) {
        addedLog += bookmark
    }

    override suspend fun removeBookmark(id: String) = Unit

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}

private class FakeArticleGraphRepository : ContentGraphRepository {
    override suspend fun upsert(edge: ContentEdge) = Unit
    override suspend fun removeFor(reference: ContentReference) = Unit

    override fun getRelated(reference: ContentReference): Flow<PagingData<RelatedContent>> =
        staticPagingData(emptyList())

    override suspend fun rebuild(reference: ContentReference): Int = 0
}

/** Rendered smoke coverage for the reader article detail page. */
@OptIn(ExperimentalTestApi::class)
class ArticleDetailPageSmokeTest {

    @Test
    fun rendersTheArticleAndTogglesItsBookmark() = runComposeUiTest {
        val reader = FakeReaderRepository()
        val bookmarks = FakeBookmarkRepository()
        val di = testAppDi {
            bindProvider<ReaderRepository>(overrides = true) { reader }
            bindProvider<BookmarkRepository>(overrides = true) { bookmarks }
            bindProvider<ContentGraphRepository>(overrides = true) { FakeArticleGraphRepository() }
        }
        setContent {
            PageTestHost(di = di, page = ArticleDetailPage("article-1"))
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Article body").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Article body").assertIsDisplayed()
        assertTrue(onAllNodesWithText("Article title").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("Test Feed").assertIsDisplayed()

        onNodeWithTag(BOOKMARK_ACTION_TAG).performClick()
        waitUntil(timeoutMillis = 10_000) { reader.markedBookmarks.isNotEmpty() }
        assertEquals(listOf("article-1" to true), reader.markedBookmarks)
        assertEquals(1, bookmarks.added.size)
    }

    @Test
    fun aMissingArticleRendersTheErrorSlot() = runComposeUiTest {
        val reader = FakeReaderRepository(failure = IllegalStateException("article-broken"))
        val di = testAppDi {
            bindProvider<ReaderRepository>(overrides = true) { reader }
            bindProvider<BookmarkRepository>(overrides = true) { FakeBookmarkRepository() }
            bindProvider<ContentGraphRepository>(overrides = true) { FakeArticleGraphRepository() }
        }
        setContent {
            PageTestHost(di = di, page = ArticleDetailPage("missing"))
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("article-broken").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("article-broken").assertIsDisplayed()
        onNodeWithText("Article body").assertDoesNotExist()
    }
}
