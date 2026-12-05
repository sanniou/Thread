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

class FeedReducerV2Test {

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
    private val third = first.copy(id = "tieba:3", title = "第三条")

    @Test
    fun filtersAndSortsComeFromTheActiveSourceCapabilities() {
        val tiebaState = allSources.copy(selectedSourceId = "tieba")
        // Tieba's channel feed has no filter/sort axes beyond latest.
        assertEquals(listOf(FeedFilterKindV2.Latest), tiebaState.availableFilters)
        assertEquals(listOf(FeedSortV2.LatestActivity), tiebaState.availableSorts)

        // Discourse declares hot/unread and order, so those chips appear.
        val discourseState = allSources.copy(selectedSourceId = "discourse")
        assertTrue(FeedFilterKindV2.Hot in discourseState.availableFilters)
        assertTrue(FeedFilterKindV2.Unread in discourseState.availableFilters)
        assertTrue(FeedSortV2.Created in discourseState.availableSorts)
        // Following has no domain feed filter, so no source may advertise it.
        assertFalse(FeedFilterKindV2.Following in discourseState.availableFilters)
    }

    /**
     * The request the state describes must carry every axis it holds. `period`, `tags` and the
     * category scope were previously dropped in `query()`, so the connector never saw them.
     */
    @Test
    fun queryCarriesPeriodTagsAndTheCategorySlug() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            filter = FeedFilterKindV2.Hot,
            period = "weekly",
            tags = listOf("kotlin", "compose"),
            categoryId = "7",
            categorySlug = "engineering",
        )

        val query = state.query()

        assertEquals("weekly", query.period)
        assertEquals(listOf("kotlin", "compose"), query.tags)
        assertEquals("7", query.categoryId)
        assertEquals("engineering", query.categorySlug)
    }

    @Test
    fun selectingPeriodTagsOrCategoryRestartsPagingWithTheNewRequest() {
        val ready = allSources.copy(
            selectedSourceId = "discourse",
            phase = FeedLoadPhaseV2.Ready,
            items = listOf(first),
            sourceTokens = mapOf("discourse" to PageToken("next")),
        )

        val period = FeedReducerV2.reduce(ready, FeedEventV2.SelectPeriod("monthly"))
        assertEquals("monthly", period.state.period)
        assertTrue(period.state.sourceTokens.isEmpty(), "a new axis must not reuse a token")
        assertEquals("monthly", period.loads().single().query.period)

        val tags = FeedReducerV2.reduce(ready, FeedEventV2.SetTags(listOf("kotlin")))
        assertEquals(listOf("kotlin"), tags.state.tags)
        assertEquals(listOf("kotlin"), tags.loads().single().query.tags)

        val category = FeedReducerV2.reduce(
            ready,
            FeedEventV2.SelectCategory(categoryId = "7", categorySlug = "engineering"),
        )
        assertEquals("7", category.state.categoryId)
        assertEquals("engineering", category.state.categorySlug)
        assertEquals("engineering", category.loads().single().query.categorySlug)
    }

    @Test
    fun clearingTheCategoryClearsItsSlugAndARepeatSelectionIsANoOp() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            phase = FeedLoadPhaseV2.Ready,
            categoryId = "7",
            categorySlug = "engineering",
        )

        val cleared = FeedReducerV2.reduce(state, FeedEventV2.SelectCategory(null, "engineering"))
        assertNull(cleared.state.categoryId)
        assertNull(cleared.state.categorySlug, "a slug without an id cannot build a path feed")

        val repeat = FeedReducerV2.reduce(state, FeedEventV2.SelectCategory("7", "engineering"))
        assertTrue(repeat.effects.isEmpty(), "the same selection must not restart the read")
    }

    @Test
    fun clearFiltersAlsoDropsPeriodTagsAndTheCategory() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            phase = FeedLoadPhaseV2.Ready,
            period = "weekly",
            tags = listOf("kotlin"),
            categoryId = "7",
            categorySlug = "engineering",
        )
        assertTrue(state.hasActiveFilters)

        val cleared = FeedReducerV2.reduce(state, FeedEventV2.ClearFilters).state

        assertNull(cleared.period)
        assertTrue(cleared.tags.isEmpty())
        assertNull(cleared.categoryId)
        assertNull(cleared.categorySlug)
    }

    private fun FeedReductionV2.loads(): List<FeedEffectV2.Load> =
        effects.filterIsInstance<FeedEffectV2.Load>()

    @Test
    fun unadvertisedFilterIsIgnoredWithoutEffects() {
        val state = allSources.copy(selectedSourceId = "tieba", phase = FeedLoadPhaseV2.Ready)
        val reduction = FeedReducerV2.reduce(state, FeedEventV2.SelectFilter(FeedFilterKindV2.Hot))

        assertEquals(FeedFilterKindV2.Latest, reduction.state.filter)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun switchingSourceResetsUnavailableFilterAndRestoresPerSourceSort() {
        var state = allSources.copy(
            selectedSourceId = "discourse",
            filter = FeedFilterKindV2.Hot,
            sort = FeedSortV2.Created,
            sortBySource = mapOf("discourse" to FeedSortV2.Created),
            phase = FeedLoadPhaseV2.Ready,
        )

        state = FeedReducerV2.reduce(state, FeedEventV2.SelectSource("tieba")).state
        assertEquals(FeedFilterKindV2.Latest, state.filter)
        assertEquals(FeedSortV2.LatestActivity, state.sort)
        assertTrue(state.items.isEmpty())

        state = FeedReducerV2.reduce(state, FeedEventV2.SelectSource("discourse")).state
        assertEquals(FeedSortV2.Created, state.sort)
    }

    @Test
    fun filterChangeClearsRowsAndRequestsPageZero() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
        )
        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.SelectFilter(FeedFilterKindV2.Unread),
        )

        assertEquals(FeedFilterKindV2.Unread, reduction.state.filter)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(FeedLoadPhaseV2.Loading, reduction.state.phase)
        val load = reduction.effects.filterIsInstance<FeedEffectV2.Load>().single()
        assertFalse(load.append)
        assertTrue(load.query.tokens.isEmpty())
        assertEquals(FeedFilterKindV2.Unread, load.query.filter)
    }

    @Test
    fun refreshKeepsRowsAndOffersNewItemsPill() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
        )
        val refreshing = FeedReducerV2.reduce(state, FeedEventV2.Refresh).state
        assertEquals(FeedLoadPhaseV2.Refreshing, refreshing.phase)
        assertEquals(listOf(first), refreshing.items)

        val loaded = FeedReducerV2.reduce(
            refreshing,
            FeedEventV2.Loaded(
                append = false,
                items = listOf(second, first),
                hasMore = true,
            ),
        ).state
        assertEquals(1, loaded.newItems)
        assertEquals(listOf(first), loaded.items)
        assertEquals(listOf(second, first), loaded.pendingItems)

        val merged = FeedReducerV2.reduce(loaded, FeedEventV2.MergeNewItems)
        assertEquals(listOf(second, first), merged.state.items)
        assertEquals(0, merged.state.newItems)
        assertTrue(merged.effects.contains(FeedEffectV2.ScrollToTop))
        // The list owns its LazyListState, so the request must survive in the state: a
        // fire-and-forget effect with no payload could never reach it.
        assertEquals(1L, merged.state.scrollToTopSignal)

        val again = FeedReducerV2.reduce(
            FeedReducerV2.reduce(
                merged.state.copy(pendingItems = listOf(second)),
                FeedEventV2.MergeNewItems,
            ).state,
            FeedEventV2.MergeNewItems,
        ).state
        assertEquals(2L, again.scrollToTopSignal)
    }

    @Test
    fun aFailedReadWriteRollsTheDotBackInsteadOfKeepingIt() {
        val state = allSources.copy(items = listOf(first.copy(unread = true)), phase = FeedLoadPhaseV2.Ready)

        val toggled = FeedReducerV2.reduce(state, FeedEventV2.ToggleRead(first.id))
        assertEquals(false, toggled.state.items.single().unread)
        assertEquals(true, toggled.state.items.single().visited)

        val failed = FeedReducerV2.reduce(
            toggled.state,
            FeedEventV2.ReadFailed(first.id, "数据库锁定"),
        )
        assertEquals(true, failed.state.items.single().unread)
        assertEquals(false, failed.state.items.single().visited)
        assertTrue(failed.effects.contains(FeedEffectV2.Notify("数据库锁定")))
    }

    @Test
    fun appendDeduplicatesAndReportsHasMore() {
        val state = allSources.copy(items = listOf(first), phase = FeedLoadPhaseV2.LoadingMore)
        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.Loaded(append = true, items = listOf(first, second), hasMore = false),
        )

        assertEquals(listOf(first, second), reduction.state.items)
        assertFalse(reduction.state.hasMore)
        assertEquals(FeedLoadPhaseV2.Ready, reduction.state.phase)
    }

    @Test
    fun staleAppendTokenRestartsWithoutReusingIt() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.LoadingMore,
            sourceTokens = mapOf("tieba" to PageToken("stale")),
            hasMore = true,
        )

        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.LoadFailed(
                message = "stale token",
                append = true,
                staleToken = true,
            ),
        )

        assertTrue(reduction.state.items.isEmpty())
        assertTrue(reduction.state.sourceTokens.isEmpty())
        assertEquals(FeedLoadPhaseV2.Loading, reduction.state.phase)
        val load = reduction.effects.filterIsInstance<FeedEffectV2.Load>().single()
        assertFalse(load.append)
        assertTrue(load.query.tokens.isEmpty())
    }

    @Test
    fun lastPageDoesNotFabricateMoreWhenNoTokenIsReturned() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.LoadingMore,
            sourceTokens = mapOf("tieba" to PageToken("last")),
            hasMore = true,
        )

        val loaded = FeedReducerV2.reduce(
            state,
            FeedEventV2.Loaded(
                append = true,
                items = listOf(second),
                tokens = emptyMap(),
                hasMore = false,
            ),
        )

        assertEquals(listOf(first, second), loaded.state.items)
        assertFalse(loaded.state.hasMore)
        assertTrue(loaded.state.sourceTokens.isEmpty())
    }

    @Test
    fun loadFailureKeepsCachedRowsAsInlineBanner() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Refreshing,
        )
        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.LoadFailed("网络不可用", append = false, offline = true),
        )

        assertEquals(listOf(first), reduction.state.items)
        assertEquals("网络不可用", reduction.state.bannerMessage)
        assertTrue(reduction.state.offline)
        assertEquals(null, reduction.state.errorMessage)
    }

    @Test
    fun emptyFailureBecomesFullPaneError() {
        val state = allSources.copy(items = emptyList(), phase = FeedLoadPhaseV2.Loading)
        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.LoadFailed("加载失败", append = false),
        )

        assertEquals("加载失败", reduction.state.errorMessage)
        assertEquals(FeedLoadPhaseV2.Ready, reduction.state.phase)
        assertEquals(
            ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.Error,
            reduction.state.emptyReason(),
        )
    }

    @Test
    fun selectionSupportsPlainShiftRangeAndSelectAll() {
        var state = allSources.copy(
            items = listOf(first, second, third),
            phase = FeedLoadPhaseV2.Ready,
        )

        state = FeedReducerV2.reduce(state, FeedEventV2.ToggleSelectionMode).state
        assertTrue(state.selectionMode)

        state = FeedReducerV2.reduce(state, FeedEventV2.ItemClicked(first.id)).state
        assertEquals(setOf(first.id), state.selectedIds)
        assertEquals(first.id, state.selectionAnchorId)

        state = FeedReducerV2.reduce(
            state,
            FeedEventV2.ItemClicked(third.id, range = true),
        ).state
        assertEquals(setOf(first.id, second.id, third.id), state.selectedIds)

        state = FeedReducerV2.reduce(state, FeedEventV2.SelectAll).state
        assertEquals(3, state.selectedIds.size)

        state = FeedReducerV2.reduce(state, FeedEventV2.ClearSelection).state
        assertFalse(state.selectionMode)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun longPressOpensMenuAndNotInterestedHidesThenUndoRestoresPosition() {
        var state = allSources.copy(
            items = listOf(first, second, third),
            phase = FeedLoadPhaseV2.Ready,
        )
        state = FeedReducerV2.reduce(state, FeedEventV2.ItemLongPressed(second.id)).state
        assertEquals(second.id, state.menuItemId)

        val hidden = FeedReducerV2.reduce(state, FeedEventV2.NotInterested(second.id))
        assertEquals(listOf(first, third), hidden.state.items)
        assertEquals(1, hidden.state.hiddenByFilter)
        assertEquals(1, hidden.state.hiddenItems.size)
        assertTrue(hidden.effects.any { it is FeedEffectV2.PersistNotInterested })
        val notify = hidden.effects.filterIsInstance<FeedEffectV2.Notify>().single()
        assertEquals(second.id, notify.undoItemId)

        val undone = FeedReducerV2.reduce(hidden.state, FeedEventV2.UndoNotInterested(second.id))
        assertEquals(listOf(first, second, third), undone.state.items)
        assertEquals(0, undone.state.hiddenByFilter)
    }

    @Test
    fun notInterestedIsUnavailableWhenTheDialectDoesNotAdvertiseIt() {
        val plain = FeedSourceV2(
            id = "nmb",
            name = "NMBXD",
            accent = ThreadSourceV2.Nmbxd,
            capabilities = ai.saniou.thread.domain.model.SourceCapabilities(
                supportsFeedAggregation = true,
            ),
        )
        val state = FeedStateV2(
            sources = listOf(plain),
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
        )
        val reduction = FeedReducerV2.reduce(state, FeedEventV2.NotInterested(first.id))

        assertEquals(listOf(first), reduction.state.items)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun searchSubmitAndDismissReloadTheFeed() {
        val state = allSources.copy(phase = FeedLoadPhaseV2.Ready, searchOpen = true)
        val typed = FeedReducerV2.reduce(state, FeedEventV2.SearchQueryChanged("compose")).state
        val submitted = FeedReducerV2.reduce(typed, FeedEventV2.SearchSubmitted)

        assertEquals("compose", submitted.state.appliedQuery)
        assertTrue(submitted.state.items.isEmpty())
        val load = submitted.effects.filterIsInstance<FeedEffectV2.Load>().single()
        assertEquals("compose", load.query.keyword)

        val dismissed = FeedReducerV2.reduce(submitted.state, FeedEventV2.SearchDismissed)
        assertEquals("", dismissed.state.appliedQuery)
        assertFalse(dismissed.state.searchOpen)
        assertTrue(dismissed.effects.any { it is FeedEffectV2.Load })
    }

    @Test
    fun aggregateUsesTheIntersectionAndExplainsRestrictedFilters() {
        // nmb/tieba declare latest only, so the all-source request cannot offer hot/unread.
        assertEquals(listOf(FeedFilterKindV2.Latest), allSources.availableFilters)
        assertEquals(listOf(FeedSortV2.LatestActivity), allSources.availableSorts)
        assertEquals("部分来源不支持：热门、未读", allSources.filterRestrictionNote)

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
            filter = FeedFilterKindV2.Following,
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
