package ai.saniou.thread.domain.usecase.feed

import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.feed.FeedRefreshReport
import ai.saniou.thread.domain.model.feed.SourceFeedFailure
import ai.saniou.thread.domain.usecase.support.FakeFeedRepository
import ai.saniou.thread.domain.usecase.support.FakeSourceRepository
import ai.saniou.thread.domain.usecase.support.TimelineCall
import ai.saniou.thread.domain.usecase.support.topic
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeedUseCasesTest {
    @Test
    fun timelineForwardsDefaults() = runTest {
        val repository = FakeFeedRepository()

        val flow = GetTimelineUseCase(repository)()

        assertSame(repository.timelineFlow, flow)
        assertEquals(
            listOf(TimelineCall(sourceIds = null, includeReader = true, socialSourceIds = null, includeSocial = true)),
            repository.timelineCalls,
        )
    }

    @Test
    fun timelineForwardsExplicitSelection() = runTest {
        val repository = FakeFeedRepository()

        GetTimelineUseCase(repository)(
            sourceIds = setOf("nmb"),
            includeReader = false,
            socialSourceIds = setOf("mastodon"),
            includeSocial = true,
        )

        assertEquals(
            listOf(
                TimelineCall(
                    sourceIds = setOf("nmb"),
                    includeReader = false,
                    socialSourceIds = setOf("mastodon"),
                    includeSocial = true,
                ),
            ),
            repository.timelineCalls,
        )
    }

    @Test
    fun refreshTimelineForwardsDefaultsAndReturnsReport() = runTest {
        val report = FeedRefreshReport(refreshedSourceIds = setOf("nmb"))
        val repository = FakeFeedRepository().apply { refreshReport = report }

        val result = RefreshTimelineUseCase(repository)()

        assertEquals(report, result)
        assertTrue(result.isSuccess)
        assertEquals(
            listOf(TimelineCall(sourceIds = null, includeReader = true, socialSourceIds = null, includeSocial = true)),
            repository.refreshCalls,
        )
    }

    @Test
    fun refreshTimelineForwardsExplicitSelection() = runTest {
        val repository = FakeFeedRepository()

        RefreshTimelineUseCase(repository)(
            sourceIds = setOf("tieba"),
            includeReader = false,
            socialSourceIds = setOf("mastodon"),
            includeSocial = false,
        )

        assertEquals(
            listOf(
                TimelineCall(
                    sourceIds = setOf("tieba"),
                    includeReader = false,
                    socialSourceIds = setOf("mastodon"),
                    includeSocial = false,
                ),
            ),
            repository.refreshCalls,
        )
    }

    @Test
    fun refreshTimelinePreservesPartialFailures() = runTest {
        val failure = SourceFeedFailure(sourceId = "nmb", sourceName = "NMB", message = "offline")
        val report = FeedRefreshReport(sourceFailures = listOf(failure))
        val repository = FakeFeedRepository().apply { refreshReport = report }

        val result = RefreshTimelineUseCase(repository)()

        assertTrue(!result.isSuccess)
        assertEquals(listOf(failure), result.sourceFailures)
    }

    @Test
    fun aggregatedFeedForwardsPageAndSources() = runTest {
        val page = AggregatedFeedPage(topics = listOf(topic(id = "t1")), hasMore = true)
        val repository = FakeSourceRepository().apply { aggregatedResult = Result.success(page) }

        val result = GetAggregatedFeedUseCase(repository)(page = 2, sourceIds = setOf("nmb", "tieba"))

        assertEquals(page, result.getOrThrow())
        assertEquals(listOf<Pair<Int, Set<String>?>>(2 to setOf("nmb", "tieba")), repository.aggregatedCalls)
    }

    @Test
    fun aggregatedFeedDefaultsToAllSources() = runTest {
        val repository = FakeSourceRepository()

        GetAggregatedFeedUseCase(repository)(page = 1)

        assertEquals(listOf<Pair<Int, Set<String>?>>(1 to null), repository.aggregatedCalls)
    }

    @Test
    fun aggregatedFeedPropagatesFailure() = runTest {
        val repository = FakeSourceRepository().apply {
            aggregatedResult = Result.failure(IllegalStateException("no sources"))
        }

        val result = GetAggregatedFeedUseCase(repository)(page = 1)

        assertEquals("no sources", result.exceptionOrNull()?.message)
    }
}
