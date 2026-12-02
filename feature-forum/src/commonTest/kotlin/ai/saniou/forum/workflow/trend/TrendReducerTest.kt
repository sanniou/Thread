package ai.saniou.forum.workflow.trend

import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.TrendPayload
import ai.saniou.thread.domain.source.TrendSource
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

internal class TestTrendSource(
    override val id: String,
    override val name: String = id,
    private val tabs: List<TrendTab> = emptyList(),
) : TrendSource {
    override fun getTrendTabs(): List<TrendTab> = tabs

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

internal fun testTrendTab(
    id: String,
    supportsNotInterested: Boolean = false,
    supportsHistory: Boolean = false,
) = TrendTab(
    id = id,
    name = "Tab $id",
    supportsHistory = supportsHistory,
    supportsNotInterested = supportsNotInterested,
)

internal fun testTrendItem(
    topicId: String = "topic-1",
    payload: Map<String, Any> = emptyMap(),
) = TrendItem(
    topicId = topicId,
    sourceId = "tieba",
    title = "标题",
    contentPreview = "预览",
    rank = null,
    hotness = null,
    channel = "吧",
    author = "作者",
    payload = payload,
)

class TrendReducerTest {

    private val source = TestTrendSource("tieba")
    private val tabA = testTrendTab("hot")
    private val tabB = testTrendTab("new")

    @Test
    fun sourcesLoadedReplacesAvailableSources() {
        val state = TrendReducer.reduce(
            TrendUiState(),
            TrendAction.SourcesLoaded(listOf(source)),
        )

        assertEquals(listOf(source), state.availableSources)
    }

    @Test
    fun sourceSelectionResetsTabDateAndDismissals() {
        val state = TrendUiState(
            selectedTab = tabA,
            trendParams = TrendParams(dayOffset = 3, refreshId = 9),
            dismissedTopicIds = setOf("old"),
            notInterestedInFlight = setOf("pending"),
        )

        val next = TrendReducer.reduce(
            state,
            TrendAction.SourceSelected(source, listOf(tabA, tabB)),
        )

        assertSame(source, next.selectedSource)
        assertEquals(listOf(tabA, tabB), next.availableTabs)
        assertEquals(tabA, next.selectedTab)
        assertEquals(TrendParams(dayOffset = 0, refreshId = 0), next.trendParams)
        assertEquals(emptySet<String>(), next.dismissedTopicIds)
        assertEquals(emptySet<String>(), next.notInterestedInFlight)
    }

    @Test
    fun tabSelectionKeepsHistoryOffsetButResetsRefreshAndDismissals() {
        val state = TrendUiState(
            selectedTab = tabA,
            trendParams = TrendParams(dayOffset = 2, refreshId = 5),
            dismissedTopicIds = setOf("dismissed"),
            notInterestedInFlight = setOf("pending"),
        )

        val next = TrendReducer.reduce(state, TrendAction.TabSelected(tabB))

        assertEquals(tabB, next.selectedTab)
        assertEquals(2, next.trendParams.dayOffset)
        assertEquals(0, next.trendParams.refreshId)
        assertEquals(emptySet<String>(), next.dismissedTopicIds)
        assertEquals(emptySet<String>(), next.notInterestedInFlight)
    }

    @Test
    fun dateSelectionKeepsTabAndResetsRefresh() {
        val state = TrendUiState(
            selectedTab = tabA,
            trendParams = TrendParams(dayOffset = 0, refreshId = 7),
        )

        val next = TrendReducer.reduce(state, TrendAction.DateSelected(2))

        assertEquals(tabA, next.selectedTab)
        assertEquals(2, next.trendParams.dayOffset)
        assertEquals(0, next.trendParams.refreshId)
    }

    @Test
    fun refreshUsesNewIdAndClearsDismissals() {
        val state = TrendUiState(
            trendParams = TrendParams(dayOffset = 1, refreshId = 2),
            dismissedTopicIds = setOf("dismissed"),
            notInterestedInFlight = setOf("pending"),
        )

        val next = TrendReducer.reduce(state, TrendAction.Refreshed(100))

        assertEquals(1, next.trendParams.dayOffset)
        assertEquals(100, next.trendParams.refreshId)
        assertEquals(emptySet<String>(), next.dismissedTopicIds)
        assertEquals(emptySet<String>(), next.notInterestedInFlight)
    }

    @Test
    fun notInterestedLifecycleTracksInFlightThenDismissed() {
        val started = TrendReducer.reduce(
            TrendUiState(),
            TrendAction.NotInterestedStarted("topic-1"),
        )
        assertEquals(setOf("topic-1"), started.notInterestedInFlight)
        assertEquals(emptySet<String>(), started.dismissedTopicIds)

        val finished = TrendReducer.reduce(
            started,
            TrendAction.NotInterestedFinished("topic-1"),
        )
        assertEquals(emptySet<String>(), finished.notInterestedInFlight)
        assertEquals(emptySet<String>(), finished.dismissedTopicIds)

        val succeeded = TrendReducer.reduce(
            started,
            TrendAction.NotInterestedSucceeded("topic-1"),
        )
        assertEquals(emptySet<String>(), succeeded.notInterestedInFlight)
        assertEquals(setOf("topic-1"), succeeded.dismissedTopicIds)
    }

    @Test
    fun dismissalsAreASetSoDuplicatesCollapse() {
        val state = TrendUiState(dismissedTopicIds = setOf("topic-1"))

        val next = TrendReducer.reduce(state, TrendAction.NotInterestedSucceeded("topic-1"))

        assertEquals(setOf("topic-1"), next.dismissedTopicIds)
    }

    @Test
    fun pagingFlowReplacementIsPureAndKeptByUnrelatedActions() {
        val pager: Flow<PagingData<TrendItem>> = flowOf(PagingData.empty())

        val reduced = TrendReducer.reduce(TrendUiState(), TrendAction.PagingFlowChanged(pager))

        assertSame(pager, reduced.trendPaging)
        assertSame(
            pager,
            TrendReducer.reduce(reduced, TrendAction.NotInterestedStarted("topic-1")).trendPaging,
        )
        assertSame(emptyFlow<PagingData<TrendItem>>(), TrendUiState().trendPaging)
    }

}
