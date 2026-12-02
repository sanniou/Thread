package ai.saniou.forum.workflow.trend

import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.topicdetail.FakeContentBlockRepository
import ai.saniou.forum.workflow.topicdetail.FakeReactionRepository
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.repository.TrendRepository
import ai.saniou.thread.domain.source.TrendSource
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.post.SubmitNotInterestedUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Adapter tests for [TrendViewModel]: source/tab startup, the date filter event and the state
 * paging flow (a single field of [TrendUiState]) are exposed straight from the holder.
 */
class TrendViewModelTest {

    @Test
    fun startupSourcesAndTabsComeFromTheInjectedRepository() = runForumViewModelTest {
        val harness = TrendViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals(listOf("tieba", "nmb"), viewModel.state.value.availableSources.map { it.id })
        assertEquals("tieba", viewModel.state.value.selectedSource?.id)
        assertEquals(listOf("hot", "recommend"), viewModel.state.value.availableTabs.map { it.id })
        assertEquals("hot", viewModel.state.value.selectedTab?.id)
    }

    @Test
    fun dateAndTabEventsAreForwardedToTheHolder() = runForumViewModelTest {
        val viewModel = TrendViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(TrendContract.Event.SelectDate(1))
        assertEquals(1, viewModel.state.value.trendParams.dayOffset)

        viewModel.onEvent(TrendContract.Event.SelectTab("recommend"))
        assertEquals("recommend", viewModel.state.value.selectedTab?.id)

        viewModel.onEvent(TrendContract.Event.Refresh)
        assertTrue(viewModel.state.value.trendParams.refreshId > 0)
    }

    @Test
    fun pagingFlowIsTheHolderFlow() = runForumViewModelTest {
        val harness = TrendViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        val collected = mutableListOf<PagingData<TrendItem>>()
        val statePaging = viewModel.state.value.trendPaging
        backgroundScope.launch { statePaging.collect { collected += it } }
        runCurrent()

        assertTrue(harness.repository.pagingCalls.isNotEmpty())
        assertEquals(1, collected.size)
        assertSame(statePaging, viewModel.state.value.trendPaging)
    }
}

private class TrendViewModelHarness {
    private val hotTab = testTrendTab("hot", supportsHistory = true)
    private val recommendTab = testTrendTab("recommend", supportsNotInterested = true)
    val repository = FakeTrendViewModelRepository(
        listOf(
            TestTrendSource("tieba", tabs = listOf(hotTab, recommendTab)),
            TestTrendSource("nmb", tabs = listOf(hotTab)),
        ),
    )

    fun createViewModel(): TrendViewModel = TrendViewModel(
        initialSourceId = "tieba",
        trendRepository = repository,
        submitNotInterestedUseCase = SubmitNotInterestedUseCase(FakeReactionRepository()),
        observeContentBlocks = ObserveContentBlocksUseCase(FakeContentBlockRepository()),
    )
}

private class FakeTrendViewModelRepository(
    private val sources: List<TestTrendSource>,
) : TrendRepository {
    data class Call(val sourceId: String, val tab: TrendTab, val params: TrendParams)

    val pagingCalls = mutableListOf<Call>()

    override fun getAvailableTrendSources(): List<TrendSource> = sources

    override fun getTrendSource(id: String): TrendSource? = sources.firstOrNull { it.id == id }

    override fun getTrendPagingData(
        sourceId: String,
        tab: TrendTab,
        params: TrendParams,
    ): Flow<PagingData<TrendItem>> {
        pagingCalls += Call(sourceId, tab, params)
        return flowOf(PagingData.empty())
    }
}
