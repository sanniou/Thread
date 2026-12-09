package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.dialect.FeedFilterKind
import ai.saniou.thread.feature.dialect.FeedSort
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The aggregate (all sources) scope and the per-source retry loop, split out of
 * [FeedReducerTest] so each file stays readable.
 */
class FeedReducerMultiSourceTest {

    private val tieba = FeedSource(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSource.Tieba,
        capabilities = PreviewTiebaCapabilities,
    )
    private val discourse = FeedSource(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSource.Discourse,
        capabilities = PreviewDiscourseCapabilities,
    )
    private val allSources = FeedState(sources = listOf(tieba, discourse))

    private val first = FeedItem(
        id = "tieba:1",
        sourceId = "tieba",
        sourceName = "贴吧",
        channelName = "吧名",
        title = "第一条",
        excerpt = "摘要",
        timeLabel = "1 小时前",
        unread = true,
        link = "https://example.test/1",
    )
    private val second = first.copy(id = "tieba:2", title = "第二条")

    private fun FeedReduction.loads(): List<FeedEffect.Load> =
        effects.filterIsInstance<FeedEffect.Load>()

    @Test
    fun aggregateUsesTheIntersectionAndExplainsRestrictedFilters() {
        // nmb/tieba declare latest only, so the all-source request cannot offer hot/unread.
        assertEquals(listOf(FeedFilterKind.Latest), allSources.availableFilters)
        assertEquals(listOf(FeedSort.LatestActivity), allSources.availableSorts)
        assertEquals(
            "部分来源不支持：新、未读、未见、热门、排行",
            allSources.filterRestrictionNote,
            "every chip the aggregate scope cannot serve is named",
        )

        val discourseState = allSources.copy(selectedSourceId = "discourse")
        assertTrue(FeedFilterKind.Hot in discourseState.availableFilters)
        assertNull(discourseState.filterRestrictionNote)
    }

    @Test
    fun switchingToSourceWithoutSearchDropsTheAppliedQuery() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            appliedQuery = "kotlin",
            searchQuery = "kotlin",
            searchOpen = true,
            phase = FeedLoadPhase.Ready,
        )

        val reduction = FeedReducer.reduce(state, FeedEvent.SelectSource("tieba"))

        assertEquals("", reduction.state.appliedQuery)
        assertFalse(reduction.state.searchOpen)
        val load = reduction.effects.filterIsInstance<FeedEffect.Load>().single()
        assertNull(load.query.keyword)
    }

    @Test
    fun loadedFailuresShowBannerAndRowsUntilDismissed() {
        val failure = FeedSourceFailure("nmb", "NMBXD", "A岛超时")
        val state = allSources.copy(phase = FeedLoadPhase.Loading)
        val loaded = FeedReducer.reduce(
            state,
            FeedEvent.Loaded(append = false, items = listOf(first), failures = listOf(failure)),
        ).state

        assertTrue(loaded.showsSourceFailures)
        assertEquals("NMBXD", loaded.failedSourceNames)
        assertEquals(listOf(first), loaded.items)

        val dismissed = FeedReducer.reduce(loaded, FeedEvent.DismissBanner).state
        assertFalse(dismissed.showsSourceFailures)
        assertEquals(listOf(first), dismissed.items)
        assertEquals(listOf(failure), dismissed.sourceFailures)
    }

    @Test
    fun retryFailedSourcesRepeatsTheActiveQueryForFailedSourcesOnly() {
        val failure = FeedSourceFailure("discourse", "Linux.do", "网关错误")
        val state = allSources.copy(
            selectedSourceId = "discourse",
            filter = FeedFilterKind.Hot,
            sort = FeedSort.Created,
            items = listOf(first),
            phase = FeedLoadPhase.Ready,
            sourceFailures = listOf(failure),
            sourceTokens = mapOf("discourse" to PageToken("token")),
            failuresDismissed = true,
        )

        val reduction = FeedReducer.reduce(state, FeedEvent.RetryFailedSources)

        val effect = reduction.effects.filterIsInstance<FeedEffect.RetrySources>().single()
        assertEquals(setOf("discourse"), effect.sourceIds)
        assertNull(effect.query.sourceId)
        assertEquals(FeedFilterKind.Hot, effect.query.filter)
        assertEquals(FeedSort.Created, effect.query.sort)
        assertEquals(mapOf("discourse" to PageToken("token")), effect.query.tokens)
        assertEquals(setOf("discourse"), reduction.state.retryingSourceIds)
        assertTrue(reduction.state.showsSourceFailures)
    }

    @Test
    fun sourcesRetriedMergesRowsAndClearsOnlyRecoveredFailures() {
        val nmbFailure = FeedSourceFailure("nmb", "NMBXD", "A岛超时")
        val tiebaFailure = FeedSourceFailure("tieba", "贴吧", "网络错误")
        val nmbItem = first.copy(id = "nmb:9", sourceId = "nmb", sourceName = "NMBXD")
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhase.Ready,
            sourceFailures = listOf(nmbFailure, tiebaFailure),
            retryingSourceIds = setOf("nmb", "tieba"),
        )

        val recovered = FeedReducer.reduce(
            state,
            FeedEvent.SourcesRetried(
                sourceIds = setOf("nmb"),
                items = listOf(nmbItem),
                hasMore = false,
            ),
        ).state

        assertEquals(listOf(first, nmbItem), recovered.items)
        assertEquals(listOf(tiebaFailure), recovered.sourceFailures)
        assertEquals(setOf("tieba"), recovered.retryingSourceIds)
        assertTrue(recovered.showsSourceFailures)
    }

    @Test
    fun sourceRetryFailureKeepsFailuresAndReportsRetryError() {
        val failure = FeedSourceFailure("nmb", "NMBXD", "A岛超时")
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhase.Ready,
            sourceFailures = listOf(failure),
            retryingSourceIds = setOf("nmb"),
        )

        val failed = FeedReducer.reduce(state, FeedEvent.SourceRetryFailed("仍然超时")).state

        assertEquals(listOf(failure), failed.sourceFailures)
        assertTrue(failed.retryingSourceIds.isEmpty())
        assertEquals("仍然超时", failed.retryError)
        assertTrue(failed.showsSourceFailures)

        val dismissed = FeedReducer.reduce(failed, FeedEvent.DismissBanner).state
        assertNull(dismissed.retryError)
        assertFalse(dismissed.showsSourceFailures)
    }

    @Test
    fun allFailedLoadClearsPartialFailures() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhase.Refreshing,
            sourceFailures = listOf(FeedSourceFailure("nmb", "NMBXD", "A岛超时")),
        )

        val failed = FeedReducer.reduce(
            state,
            FeedEvent.LoadFailed("网络不可用", append = false, offline = true),
        ).state

        assertTrue(failed.sourceFailures.isEmpty())
        assertEquals("网络不可用", failed.bannerMessage)
        assertEquals(listOf(first), failed.items)
    }

    @Test
    fun clearFiltersResetsSourceFilterAndQuery() {
        val state = allSources.copy(
            selectedSourceId = "tieba",
            filter = FeedFilterKind.Hot,
            appliedQuery = "compose",
            phase = FeedLoadPhase.Ready,
        )
        val reduction = FeedReducer.reduce(state, FeedEvent.ClearFilters)

        assertEquals(null, reduction.state.selectedSourceId)
        assertEquals(FeedFilterKind.Latest, reduction.state.filter)
        assertEquals("", reduction.state.appliedQuery)
        assertTrue(reduction.effects.any { it is FeedEffect.Load })
    }
}
