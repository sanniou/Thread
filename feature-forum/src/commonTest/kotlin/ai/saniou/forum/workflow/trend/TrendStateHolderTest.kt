package ai.saniou.forum.workflow.trend

import ai.saniou.forum.workflow.trend.TrendContract.Effect
import ai.saniou.forum.workflow.trend.TrendContract.Event
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.TrendPayload
import ai.saniou.thread.domain.repository.TrendRepository
import androidx.paging.PagingData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val TREND_NOW = 1_700_000_333_444L

@OptIn(ExperimentalCoroutinesApi::class)
class TrendStateHolderTest {

    private data class PagingCall(
        val sourceId: String,
        val tab: TrendTab,
        val params: TrendParams,
    )

    private class FakeTrendRepository(
        private val sources: List<TestTrendSource>,
    ) : TrendRepository {
        val pagingCalls = mutableListOf<PagingCall>()

        override fun getAvailableTrendSources(): List<TestTrendSource> = sources

        override fun getTrendSource(id: String): TestTrendSource? =
            sources.firstOrNull { it.id == id }

        override fun getTrendPagingData(
            sourceId: String,
            tab: TrendTab,
            params: TrendParams,
        ): Flow<PagingData<TrendItem>> {
            pagingCalls += PagingCall(sourceId, tab, params)
            return flow {
                emit(PagingData.empty())
                awaitCancellation()
            }
        }
    }

    private val hotTab = testTrendTab("hot", supportsHistory = true)
    private val recommendTab = testTrendTab("recommend", supportsNotInterested = true)

    private fun repository() = FakeTrendRepository(
        listOf(
            TestTrendSource("tieba", tabs = listOf(hotTab, recommendTab)),
            TestTrendSource("nmb", tabs = listOf(hotTab)),
        ),
    )

    private fun TestScope.createHolder(
        repository: FakeTrendRepository,
        initialSourceId: String = "tieba",
        submit: suspend (String, String, String?) -> Result<String> =
            { _, _, _ -> Result.success("ok") },
    ) = TrendStateHolder(
        dependencies = TrendDependencies(
            initialSourceId = initialSourceId,
            repository = repository,
            submitNotInterested = submit,
            observeContentBlocks = { flowOf(emptyList()) },
            now = { TREND_NOW },
        ),
        scope = backgroundScope,
    )

    private fun TestScope.collectEffects(holder: TrendStateHolder): List<Effect> {
        val effects = mutableListOf<Effect>()
        backgroundScope.launch { holder.effect.collect { effects += it } }
        runCurrent()
        return effects
    }

    @Test
    fun startupLoadsSourcesAndSelectsInitialSource() = runTest {
        val repository = repository()
        val holder = createHolder(repository)
        runCurrent()

        assertEquals(listOf("tieba", "nmb"), holder.state.value.availableSources.map { it.id })
        assertEquals("tieba", holder.state.value.selectedSource?.id)
        assertEquals(listOf(hotTab, recommendTab), holder.state.value.availableTabs)
        assertEquals(hotTab, holder.state.value.selectedTab)
        assertEquals(TrendParams(dayOffset = 0, refreshId = 0), holder.state.value.trendParams)
    }

    @Test
    fun unknownInitialSourceFallsBackToFirstAvailable() = runTest {
        val holder = createHolder(repository(), initialSourceId = "missing")
        runCurrent()

        assertEquals("tieba", holder.state.value.selectedSource?.id)
    }

    @Test
    fun pagingFollowsTabDateAndRefreshRequests() = runTest {
        val repository = repository()
        val holder = createHolder(repository)
        backgroundScope.launch { holder.state.value.trendPaging.collect {} }
        runCurrent()

        assertEquals("tieba", repository.pagingCalls.last().sourceId)
        assertEquals(hotTab, repository.pagingCalls.last().tab)

        holder.onEvent(Event.SelectTab(recommendTab.id))
        runCurrent()
        assertEquals(recommendTab, repository.pagingCalls.last().tab)

        holder.onEvent(Event.SelectDate(dayOffset = 2))
        runCurrent()
        assertEquals(2, repository.pagingCalls.last().params.dayOffset)
        assertEquals(0, repository.pagingCalls.last().params.refreshId)

        holder.onEvent(Event.Refresh)
        runCurrent()
        assertEquals(TREND_NOW, repository.pagingCalls.last().params.refreshId)
    }

    @Test
    fun initialStateCarriesTheTrendPagingFlow() = runTest {
        val repository = repository()
        val holder = createHolder(repository)

        // The paging flow is one field of the state snapshot, not a parallel holder property.
        val paging = holder.state.value.trendPaging
        backgroundScope.launch { paging.collect {} }
        runCurrent()

        assertEquals("tieba", repository.pagingCalls.last().sourceId)
        assertEquals(hotTab, repository.pagingCalls.last().tab)
    }

    @Test
    fun unrelatedStateChangesKeepThePagingFlowIdentity() = runTest {
        val repository = repository()
        val holder = createHolder(repository)
        runCurrent()
        holder.onEvent(Event.SelectTab(recommendTab.id))
        runCurrent()
        val paging = holder.state.value.trendPaging
        val callsBefore = repository.pagingCalls.size

        holder.onEvent(Event.NotInterested(testTrendItem(topicId = "topic-1")))
        runCurrent()

        assertEquals(setOf("topic-1"), holder.state.value.dismissedTopicIds)
        assertSame(paging, holder.state.value.trendPaging)
        assertEquals(callsBefore, repository.pagingCalls.size)
    }

    @Test
    fun threadItemEmitsThreadNavigation() = runTest {
        val holder = createHolder(repository())
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OnTrendItemClick(testTrendItem(topicId = "thread-9")))
        runCurrent()

        assertEquals(listOf(Effect.NavigateToThread("thread-9", "tieba")), effects)
    }

    @Test
    fun aggregateItemEmitsTopicHubNavigation() = runTest {
        val holder = createHolder(repository())
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(
            Event.OnTrendItemClick(
                testTrendItem(
                    topicId = "item-1",
                    payload = mapOf(
                        TrendPayload.TOPIC_HUB_ID to "hub-5",
                        TrendPayload.TOPIC_HUB_NAME to "Kotlin 话题",
                    ),
                ),
            ),
        )
        runCurrent()

        assertEquals(
            listOf(Effect.NavigateToTopicHub("hub-5", "Kotlin 话题", "tieba")),
            effects,
        )
    }

    @Test
    fun unsupportedTabRejectsNotInterested() = runTest {
        val calls = mutableListOf<String>()
        val holder = createHolder(
            repository(),
            submit = { _, topicId, _ ->
                calls += topicId
                Result.success("ok")
            },
        )
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()

        assertEquals(emptyList<String>(), calls)
        assertEquals(
            listOf(Effect.ShowSnackbar(NOT_INTERESTED_UNSUPPORTED_MESSAGE)),
            effects,
        )
        assertEquals(emptySet<String>(), holder.state.value.dismissedTopicIds)
    }

    @Test
    fun notInterestedSuccessDismissesItemWithServerMessage() = runTest {
        val calls = mutableListOf<Triple<String, String, String?>>()
        val holder = createHolder(
            repository(initialTab = recommendTab),
            submit = { sourceId, topicId, channelId ->
                calls += Triple(sourceId, topicId, channelId)
                Result.success("已处理")
            },
        )
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(
            Event.NotInterested(
                testTrendItem(
                    topicId = "topic-7",
                    payload = mapOf(TrendPayload.CHANNEL_ID to "channel-3"),
                ),
            ),
        )
        runCurrent()

        assertEquals(
            listOf<Triple<String, String, String?>>(Triple("tieba", "topic-7", "channel-3")),
            calls,
        )
        assertEquals(setOf("topic-7"), holder.state.value.dismissedTopicIds)
        assertEquals(emptySet<String>(), holder.state.value.notInterestedInFlight)
        assertEquals(listOf(Effect.ShowSnackbar("已处理")), effects)
    }

    @Test
    fun notInterestedBlankMessageFallsBackToDefault() = runTest {
        val holder = createHolder(
            repository(initialTab = recommendTab),
            submit = { _, _, _ -> Result.success("   ") },
        )
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()

        assertEquals(
            listOf(Effect.ShowSnackbar(NOT_INTERESTED_DEFAULT_MESSAGE)),
            effects,
        )
    }

    @Test
    fun notInterestedFailureClearsInFlightAndDoesNotDismiss() = runTest {
        val holder = createHolder(
            repository(initialTab = recommendTab),
            submit = { _, _, _ -> Result.failure(IllegalStateException("boom")) },
        )
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()

        assertEquals(emptySet<String>(), holder.state.value.notInterestedInFlight)
        assertEquals(emptySet<String>(), holder.state.value.dismissedTopicIds)
        assertEquals(listOf(Effect.ShowSnackbar("boom")), effects)
    }

    @Test
    fun notInterestedFailureWithoutMessageUsesFallback() = runTest {
        val holder = createHolder(
            repository(initialTab = recommendTab),
            submit = { _, _, _ -> Result.failure(IllegalStateException()) },
        )
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()

        assertEquals(
            listOf(Effect.ShowSnackbar(NOT_INTERESTED_FAILED_MESSAGE)),
            effects,
        )
    }

    @Test
    fun secondNotInterestedTapWhileInFlightIsIgnored() = runTest {
        val gate = CompletableDeferred<Result<String>>()
        var calls = 0
        val holder = createHolder(
            repository(initialTab = recommendTab),
            submit = { _, _, _ ->
                calls++
                gate.await()
            },
        )
        runCurrent()

        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()
        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()

        assertEquals(1, calls)
        assertEquals(setOf("topic-1"), holder.state.value.notInterestedInFlight)

        gate.complete(Result.success("ok"))
        runCurrent()

        assertEquals(setOf("topic-1"), holder.state.value.dismissedTopicIds)
    }

    @Test
    fun switchingTabsClearsDismissedAndInFlightItems() = runTest {
        val holder = createHolder(
            repository(initialTab = recommendTab),
            submit = { _, _, _ -> Result.success("ok") },
        )
        runCurrent()
        holder.onEvent(Event.NotInterested(testTrendItem()))
        runCurrent()
        assertEquals(setOf("topic-1"), holder.state.value.dismissedTopicIds)

        holder.onEvent(Event.SelectTab(hotTab.id))
        runCurrent()

        assertEquals(emptySet<String>(), holder.state.value.dismissedTopicIds)
        assertEquals(emptySet<String>(), holder.state.value.notInterestedInFlight)
        assertEquals(hotTab, holder.state.value.selectedTab)
    }

    private fun repository(initialTab: TrendTab) = FakeTrendRepository(
        listOf(TestTrendSource("tieba", tabs = listOf(initialTab, hotTab))),
    )
}
