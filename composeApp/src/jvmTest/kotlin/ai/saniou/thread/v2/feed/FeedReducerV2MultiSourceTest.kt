package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The aggregate (all sources) scope and the per-source retry loop, split out of
 * [FeedReducerV2Test] so each file stays readable.
 */
class FeedReducerV2MultiSourceTest {

    private val tieba = FeedSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
        capabilities = PreviewTiebaCapabilities,
    )
    private val discourse = FeedSourceV2(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSourceV2.Discourse,
        capabilities = PreviewDiscourseCapabilities,
    )
    private val allSources = FeedStateV2(sources = listOf(tieba, discourse))

    private val first = FeedItemV2(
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

    private fun FeedReductionV2.loads(): List<FeedEffectV2.Load> =
        effects.filterIsInstance<FeedEffectV2.Load>()

    @Test
    fun aggregateUsesTheIntersectionAndExplainsRestrictedFilters() {
        // nmb/tieba declare latest only, so the all-source request cannot offer hot/unread.
        assertEquals(listOf(FeedFilterKindV2.Latest), allSources.availableFilters)
        assertEquals(listOf(FeedSortV2.LatestActivity), allSources.availableSorts)
        assertEquals(
            "部分来源不支持：新、未读、未见、热门、排行",
            allSources.filterRestrictionNote,
            "every chip the aggregate scope cannot serve is named",
        )

        val discourseState = allSources.copy(selectedSourceId = "discourse")
        assertTrue(FeedFilterKindV2.Hot in discourseState.availableFilters)
        assertNull(discourseState.filterRestrictionNote)
    }

    @Test
    fun switchingToSourceWithoutSearchDropsTheAppliedQuery() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            appliedQuery = "kotlin",
            searchQuery = "kotlin",
            searchOpen = true,
            phase = FeedLoadPhaseV2.Ready,
        )

        val reduction = FeedReducerV2.reduce(state, FeedEventV2.SelectSource("tieba"))

        assertEquals("", reduction.state.appliedQuery)
        assertFalse(reduction.state.searchOpen)
        val load = reduction.effects.filterIsInstance<FeedEffectV2.Load>().single()
        assertNull(load.query.keyword)
    }

    @Test
    fun loadedFailuresShowBannerAndRowsUntilDismissed() {
        val failure = FeedSourceFailureV2("nmb", "NMBXD", "A岛超时")
        val state = allSources.copy(phase = FeedLoadPhaseV2.Loading)
        val loaded = FeedReducerV2.reduce(
            state,
            FeedEventV2.Loaded(append = false, items = listOf(first), failures = listOf(failure)),
        ).state

        assertTrue(loaded.showsSourceFailures)
        assertEquals("NMBXD", loaded.failedSourceNames)
        assertEquals(listOf(first), loaded.items)

        val dismissed = FeedReducerV2.reduce(loaded, FeedEventV2.DismissBanner).state
        assertFalse(dismissed.showsSourceFailures)
        assertEquals(listOf(first), dismissed.items)
        assertEquals(listOf(failure), dismissed.sourceFailures)
    }

    @Test
    fun retryFailedSourcesRepeatsTheActiveQueryForFailedSourcesOnly() {
        val failure = FeedSourceFailureV2("discourse", "Linux.do", "网关错误")
        val state = allSources.copy(
            selectedSourceId = "discourse",
            filter = FeedFilterKindV2.Hot,
            sort = FeedSortV2.Created,
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
            sourceFailures = listOf(failure),
            sourceTokens = mapOf("discourse" to PageToken("token")),
            failuresDismissed = true,
        )

        val reduction = FeedReducerV2.reduce(state, FeedEventV2.RetryFailedSources)

        val effect = reduction.effects.filterIsInstance<FeedEffectV2.RetrySources>().single()
        assertEquals(setOf("discourse"), effect.sourceIds)
        assertNull(effect.query.sourceId)
        assertEquals(FeedFilterKindV2.Hot, effect.query.filter)
        assertEquals(FeedSortV2.Created, effect.query.sort)
        assertEquals(mapOf("discourse" to PageToken("token")), effect.query.tokens)
        assertEquals(setOf("discourse"), reduction.state.retryingSourceIds)
        assertTrue(reduction.state.showsSourceFailures)
    }

    @Test
    fun sourcesRetriedMergesRowsAndClearsOnlyRecoveredFailures() {
        val nmbFailure = FeedSourceFailureV2("nmb", "NMBXD", "A岛超时")
        val tiebaFailure = FeedSourceFailureV2("tieba", "贴吧", "网络错误")
        val nmbItem = first.copy(id = "nmb:9", sourceId = "nmb", sourceName = "NMBXD")
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
            sourceFailures = listOf(nmbFailure, tiebaFailure),
            retryingSourceIds = setOf("nmb", "tieba"),
        )

        val recovered = FeedReducerV2.reduce(
            state,
            FeedEventV2.SourcesRetried(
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
        val failure = FeedSourceFailureV2("nmb", "NMBXD", "A岛超时")
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
            sourceFailures = listOf(failure),
            retryingSourceIds = setOf("nmb"),
        )

        val failed = FeedReducerV2.reduce(state, FeedEventV2.SourceRetryFailed("仍然超时")).state

        assertEquals(listOf(failure), failed.sourceFailures)
        assertTrue(failed.retryingSourceIds.isEmpty())
        assertEquals("仍然超时", failed.retryError)
        assertTrue(failed.showsSourceFailures)

        val dismissed = FeedReducerV2.reduce(failed, FeedEventV2.DismissBanner).state
        assertNull(dismissed.retryError)
        assertFalse(dismissed.showsSourceFailures)
    }

    @Test
    fun allFailedLoadClearsPartialFailures() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Refreshing,
            sourceFailures = listOf(FeedSourceFailureV2("nmb", "NMBXD", "A岛超时")),
        )

        val failed = FeedReducerV2.reduce(
            state,
            FeedEventV2.LoadFailed("网络不可用", append = false, offline = true),
        ).state

        assertTrue(failed.sourceFailures.isEmpty())
        assertEquals("网络不可用", failed.bannerMessage)
        assertEquals(listOf(first), failed.items)
    }

    @Test
    fun clearFiltersResetsSourceFilterAndQuery() {
        val state = allSources.copy(
            selectedSourceId = "tieba",
            filter = FeedFilterKindV2.Hot,
            appliedQuery = "compose",
            phase = FeedLoadPhaseV2.Ready,
        )
        val reduction = FeedReducerV2.reduce(state, FeedEventV2.ClearFilters)

        assertEquals(null, reduction.state.selectedSourceId)
        assertEquals(FeedFilterKindV2.Latest, reduction.state.filter)
        assertEquals("", reduction.state.appliedQuery)
        assertTrue(reduction.effects.any { it is FeedEffectV2.Load })
    }
}
