package ai.saniou.thread.feature.trend

import ai.saniou.forum.workflow.trend.TrendPage
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.repository.TrendRepository
import ai.saniou.thread.domain.source.TrendSource
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.PageTestTopicRepository
import ai.saniou.thread.feature.pageTestTopicMetadata
import ai.saniou.thread.feature.staticPagingData
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

private const val TREND_SOURCE_ID = "nmb"

private class TestTrendSource : TrendSource {
    override val id: String = TREND_SOURCE_ID
    override val name: String = "TestTrend"

    override fun getTrendTabs(): List<TrendTab> = listOf(
        TrendTab(id = "hot", name = "Hot"),
    )

    override suspend fun fetchTrendData(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<List<TrendItem>> = Result.success(emptyList())

    override fun trendDataEnded(
        tab: TrendTab,
        params: TrendParams,
        trends: List<TrendItem>,
    ): Boolean = true
}

private class FakeTrendRepository(
    private val items: List<TrendItem> = emptyList(),
    private val failure: Throwable? = null,
) : TrendRepository {
    private val source = TestTrendSource()

    override fun getAvailableTrendSources(): List<TrendSource> = listOf(source)

    override fun getTrendSource(id: String): TrendSource? = source.takeIf { it.id == id }

    override fun getTrendPagingData(
        sourceId: String,
        tab: TrendTab,
        params: TrendParams,
    ): Flow<PagingData<TrendItem>> = if (failure != null) {
        Pager(PagingConfig(pageSize = 1)) { FailingTrendPagingSource(failure) }.flow
    } else {
        staticPagingData(items)
    }
}

private class FailingTrendPagingSource(
    private val failure: Throwable,
) : PagingSource<Int, TrendItem>() {
    override fun getRefreshKey(state: PagingState<Int, TrendItem>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, TrendItem> =
        LoadResult.Error(failure)
}

/** Rendered smoke coverage for the trend page and its item navigation effect. */
@OptIn(ExperimentalTestApi::class)
class TrendPageSmokeTest {

    private fun trendDi(
        repository: FakeTrendRepository,
        topics: PageTestTopicRepository = PageTestTopicRepository(),
    ) = topics to testAppDi {
        bindProvider<TrendRepository>(overrides = true) { repository }
        bindProvider<TopicRepository>(overrides = true) { topics }
        bindProvider<SourceRepository>(overrides = true) {
            PageTestSourceRepository(emptyList())
        }
    }

    @Test
    fun rendersTheTrendSourceAndOpensAThreadOnClick() = runComposeUiTest {
        val topics = PageTestTopicRepository().apply {
            metadata = { _, topicId ->
                flowOf(pageTestTopicMetadata(id = topicId, title = "Topic detail"))
            }
        }
        val repository = FakeTrendRepository(
            items = listOf(
                TrendItem(
                    topicId = "trend-topic-1",
                    sourceId = TREND_SOURCE_ID,
                    title = "Trend title",
                    contentPreview = "Trend preview",
                    rank = 1,
                    hotness = "12k",
                    channel = "Test Channel",
                    author = "Alice",
                ),
            ),
        )
        val (_, di) = trendDi(repository, topics)
        setContent {
            PageTestHost(di = di, page = TrendPage())
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Trend title").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("TestTrend").assertIsDisplayed()
        onNodeWithText("Trend title").assertIsDisplayed()
        onNodeWithText("Trend preview").assertIsDisplayed()

        onNodeWithText("Trend title").performClick()
        waitUntil(timeoutMillis = 10_000) {
            topics.metadataCalls.any { it.second == "trend-topic-1" }
        }
        onNodeWithText("Topic detail").assertIsDisplayed()
    }

    @Test
    fun pagingFailureRendersTheErrorSlot() = runComposeUiTest {
        val repository = FakeTrendRepository(failure = IllegalStateException("trend-broken"))
        val (_, di) = trendDi(repository)
        setContent {
            PageTestHost(di = di, page = TrendPage())
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("trend-broken").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("trend-broken").assertIsDisplayed()
        assertTrue(onAllNodesWithText("Trend title").fetchSemanticsNodes().isEmpty())
    }
}
