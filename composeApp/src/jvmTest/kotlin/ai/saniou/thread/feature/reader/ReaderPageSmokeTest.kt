package ai.saniou.thread.feature.reader

import ai.saniou.reader.workflow.reader.ReaderPage
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import ai.saniou.thread.feature.StaticPagingSource
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

/** Page-level smoke coverage for [ReaderPage] driven through the real DI graph. */
@OptIn(ExperimentalTestApi::class)
class ReaderPageSmokeTest {

    private val source = FeedSource(
        id = "feed-1",
        name = "Kotlin Weekly",
        url = "https://example.invalid/feed.xml",
        type = FeedType.RSS,
    )

    private val article = Article(
        id = "article-1",
        feedSourceId = source.id,
        title = "Coroutines in depth",
        description = "A tour of structured concurrency",
        content = "A tour of structured concurrency",
        link = "https://example.invalid/article-1",
        publishDate = Instant.fromEpochMilliseconds(1_700_000_000_000),
    )

    /**
     * The reader empty state lives in `feature-reader`, whose generated resources are module
     * internal, so the page test asserts the empty-state surface through its test tag.
     */
    private val readerEmptySlotTag = "reader-empty-state"

    private fun readerDi(repository: FakeReaderRepository) = testAppDi {
        bindProvider<ReaderRepository>(overrides = true) { repository }
    }

    @Test
    fun rendersTheSourceSidebarAndArticleRows() = runComposeUiTest {
        val repository = FakeReaderRepository(sources = listOf(source), articles = listOf(article))
        val di = readerDi(repository)
        setContent {
            PageTestHost(di = di, page = ReaderPage())
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Coroutines in depth").fetchSemanticsNodes().isNotEmpty()
        }

        // The source name is rendered by both the hero and the sidebar row.
        val sourceNodes = onAllNodesWithText("Kotlin Weekly").fetchSemanticsNodes()
        kotlin.test.assertTrue(sourceNodes.size >= 2, "expected hero + sidebar, got ${sourceNodes.size}")
        onNodeWithText("Coroutines in depth").assertIsDisplayed()
        onNodeWithTag(readerEmptySlotTag).assertDoesNotExist()
    }

    @Test
    fun aReaderWithoutSourcesShowsTheAddSourceEmptyState() = runComposeUiTest {
        val repository = FakeReaderRepository(sources = emptyList(), articles = emptyList())
        val di = readerDi(repository)
        setContent {
            PageTestHost(di = di, page = ReaderPage())
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithTag(readerEmptySlotTag).fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithTag(readerEmptySlotTag).assertExists()
        onNodeWithText("Coroutines in depth").assertDoesNotExist()
    }

    private class FakeReaderRepository(
        sources: List<FeedSource>,
        private val articles: List<Article>,
    ) : ReaderRepository {
        private val sourceState = MutableStateFlow(sources)

        override fun getAllFeedSources(): Flow<List<FeedSource>> = sourceState

        override suspend fun getFeedSource(id: String): FeedSource? =
            sourceState.value.firstOrNull { it.id == id }

        override suspend fun addFeedSource(feedSource: FeedSource) = Unit

        override suspend fun updateFeedSource(feedSource: FeedSource) = Unit

        override suspend fun deleteFeedSource(id: String) = Unit

        override fun getArticlesPaging(
            feedSourceId: String?,
            query: String,
            isRead: Boolean?,
            isBookmarked: Boolean?,
        ): Flow<PagingData<Article>> = Pager(PagingConfig(pageSize = 20)) {
            StaticPagingSource(articles)
        }.flow

        override suspend fun getArticle(id: String): Article? = articles.firstOrNull { it.id == id }

        override suspend fun markArticleAsRead(id: String, isRead: Boolean) = Unit

        override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) = Unit

        override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> =
            flowOf(0 to articles.count { it.feedSourceId == feedSourceId && !it.isRead })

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

        override suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean): Result<Unit> =
            Result.success(Unit)

        override suspend fun exportSubscriptions(
            format: ReaderSubscriptionFormat,
        ): Result<String> = Result.success("")

        override suspend fun importSubscriptions(
            payload: String,
            format: ReaderSubscriptionFormat,
        ): Result<ReaderImportReport> = Result.success(ReaderImportReport())
    }
}
