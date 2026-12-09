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

class FeedReducerTest {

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
    private val third = first.copy(id = "tieba:3", title = "第三条")

    @Test
    fun filtersAndSortsComeFromTheActiveSourceCapabilities() {
        val tiebaState = allSources.copy(selectedSourceId = "tieba")
        // Tieba's channel feed has no filter/sort axes beyond latest.
        assertEquals(listOf(FeedFilterKind.Latest), tiebaState.availableFilters)
        assertEquals(listOf(FeedSort.LatestActivity), tiebaState.availableSorts)

        // Discourse declares hot/unread and order, so those chips appear.
        val discourseState = allSources.copy(selectedSourceId = "discourse")
        assertTrue(FeedFilterKind.Hot in discourseState.availableFilters)
        assertTrue(FeedFilterKind.Unread in discourseState.availableFilters)
        assertTrue(FeedSort.Created in discourseState.availableSorts)
        // The full Discourse enum is advertised, including the `new`/`unseen`/`top` reads that
        // used to have no chip at all.
        assertEquals(
            FeedFilterKind.entries,
            discourseState.availableFilters,
        )
    }

    /**
     * The request the state describes must carry every axis it holds. `period`, `tags` and the
     * category scope were previously dropped in `query()`, so the connector never saw them.
     */
    @Test
    fun queryCarriesPeriodTagsAndTheCategorySlug() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            filter = FeedFilterKind.Hot,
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
            phase = FeedLoadPhase.Ready,
            items = listOf(first),
            sourceTokens = mapOf("discourse" to PageToken("next")),
        )

        val period = FeedReducer.reduce(ready, FeedEvent.SelectPeriod("monthly"))
        assertEquals("monthly", period.state.period)
        assertTrue(period.state.sourceTokens.isEmpty(), "a new axis must not reuse a token")
        assertEquals("monthly", period.loads().single().query.period)

        val tags = FeedReducer.reduce(ready, FeedEvent.SetTags(listOf("kotlin")))
        assertEquals(listOf("kotlin"), tags.state.tags)
        assertEquals(listOf("kotlin"), tags.loads().single().query.tags)

        val category = FeedReducer.reduce(
            ready,
            FeedEvent.SelectCategory(categoryId = "7", categorySlug = "engineering"),
        )
        assertEquals("7", category.state.categoryId)
        assertEquals("engineering", category.state.categorySlug)
        assertEquals("engineering", category.loads().single().query.categorySlug)
    }

    @Test
    fun clearingTheCategoryClearsItsSlugAndARepeatSelectionIsANoOp() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            phase = FeedLoadPhase.Ready,
            categoryId = "7",
            categorySlug = "engineering",
        )

        val cleared = FeedReducer.reduce(state, FeedEvent.SelectCategory(null, "engineering"))
        assertNull(cleared.state.categoryId)
        assertNull(cleared.state.categorySlug, "a slug without an id cannot build a path feed")

        val repeat = FeedReducer.reduce(state, FeedEvent.SelectCategory("7", "engineering"))
        // A re-tap of the active tab is the “return to top” gesture, never a reload.
        assertTrue(repeat.effects.single() is FeedEffect.ScrollToTop)
        assertTrue(repeat.effects.none { it is FeedEffect.Load }, "the same selection must not restart the read")
    }

    @Test
    fun clearFiltersAlsoDropsPeriodTagsAndTheCategory() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            phase = FeedLoadPhase.Ready,
            period = "weekly",
            tags = listOf("kotlin"),
            categoryId = "7",
            categorySlug = "engineering",
        )
        assertTrue(state.hasActiveFilters)

        val cleared = FeedReducer.reduce(state, FeedEvent.ClearFilters).state

        assertNull(cleared.period)
        assertTrue(cleared.tags.isEmpty())
        assertNull(cleared.categoryId)
        assertNull(cleared.categorySlug)
    }

    private fun FeedReduction.loads(): List<FeedEffect.Load> =
        effects.filterIsInstance<FeedEffect.Load>()

    @Test
    fun unadvertisedFilterIsIgnoredWithoutEffects() {
        val state = allSources.copy(selectedSourceId = "tieba", phase = FeedLoadPhase.Ready)
        val reduction = FeedReducer.reduce(state, FeedEvent.SelectFilter(FeedFilterKind.Hot))

        assertEquals(FeedFilterKind.Latest, reduction.state.filter)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun switchingSourceResetsUnavailableFilterAndRestoresPerSourceSort() {
        var state = allSources.copy(
            selectedSourceId = "discourse",
            filter = FeedFilterKind.Hot,
            sort = FeedSort.Created,
            sortBySource = mapOf("discourse" to FeedSort.Created),
            phase = FeedLoadPhase.Ready,
        )

        state = FeedReducer.reduce(state, FeedEvent.SelectSource("tieba")).state
        assertEquals(FeedFilterKind.Latest, state.filter)
        assertEquals(FeedSort.LatestActivity, state.sort)
        assertTrue(state.items.isEmpty())

        state = FeedReducer.reduce(state, FeedEvent.SelectSource("discourse")).state
        assertEquals(FeedSort.Created, state.sort)
    }

    @Test
    fun filterChangeClearsRowsAndRequestsPageZero() {
        val state = allSources.copy(
            selectedSourceId = "discourse",
            items = listOf(first),
            phase = FeedLoadPhase.Ready,
        )
        val reduction = FeedReducer.reduce(
            state,
            FeedEvent.SelectFilter(FeedFilterKind.Unread),
        )

        assertEquals(FeedFilterKind.Unread, reduction.state.filter)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(FeedLoadPhase.Loading, reduction.state.phase)
        val load = reduction.effects.filterIsInstance<FeedEffect.Load>().single()
        assertFalse(load.append)
        assertTrue(load.query.tokens.isEmpty())
        assertEquals(FeedFilterKind.Unread, load.query.filter)
    }

    @Test
    fun refreshKeepsRowsAndOffersNewItemsPill() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhase.Ready,
        )
        val refreshing = FeedReducer.reduce(state, FeedEvent.Refresh).state
        assertEquals(FeedLoadPhase.Refreshing, refreshing.phase)
        assertEquals(listOf(first), refreshing.items)

        val loaded = FeedReducer.reduce(
            refreshing,
            FeedEvent.Loaded(
                append = false,
                items = listOf(second, first),
                hasMore = true,
            ),
        ).state
        assertEquals(1, loaded.newItems)
        assertEquals(listOf(first), loaded.items)
        assertEquals(listOf(second, first), loaded.pendingItems)

        val merged = FeedReducer.reduce(loaded, FeedEvent.MergeNewItems)
        assertEquals(listOf(second, first), merged.state.items)
        assertEquals(0, merged.state.newItems)
        assertTrue(merged.effects.contains(FeedEffect.ScrollToTop))
        // The list owns its LazyListState, so the request must survive in the state: a
        // fire-and-forget effect with no payload could never reach it.
        assertEquals(1L, merged.state.scrollToTopSignal)

        val again = FeedReducer.reduce(
            FeedReducer.reduce(
                merged.state.copy(pendingItems = listOf(second)),
                FeedEvent.MergeNewItems,
            ).state,
            FeedEvent.MergeNewItems,
        ).state
        assertEquals(2L, again.scrollToTopSignal)
    }

    @Test
    fun aFailedReadWriteRollsTheDotBackInsteadOfKeepingIt() {
        val state = allSources.copy(items = listOf(first.copy(unread = true)), phase = FeedLoadPhase.Ready)

        val toggled = FeedReducer.reduce(state, FeedEvent.ToggleRead(first.id))
        assertEquals(false, toggled.state.items.single().unread)
        assertEquals(true, toggled.state.items.single().visited)

        val failed = FeedReducer.reduce(
            toggled.state,
            FeedEvent.ReadFailed(first.id, "数据库锁定"),
        )
        assertEquals(true, failed.state.items.single().unread)
        assertEquals(false, failed.state.items.single().visited)
        assertTrue(failed.effects.contains(FeedEffect.Notify("数据库锁定")))
    }

    @Test
    fun appendDeduplicatesAndReportsHasMore() {
        val state = allSources.copy(items = listOf(first), phase = FeedLoadPhase.LoadingMore)
        val reduction = FeedReducer.reduce(
            state,
            FeedEvent.Loaded(append = true, items = listOf(first, second), hasMore = false),
        )

        assertEquals(listOf(first, second), reduction.state.items)
        assertFalse(reduction.state.hasMore)
        assertEquals(FeedLoadPhase.Ready, reduction.state.phase)
    }

    @Test
    fun staleAppendTokenRestartsWithoutReusingIt() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhase.LoadingMore,
            sourceTokens = mapOf("tieba" to PageToken("stale")),
            hasMore = true,
        )

        val reduction = FeedReducer.reduce(
            state,
            FeedEvent.LoadFailed(
                message = "stale token",
                append = true,
                staleToken = true,
            ),
        )

        assertTrue(reduction.state.items.isEmpty())
        assertTrue(reduction.state.sourceTokens.isEmpty())
        assertEquals(FeedLoadPhase.Loading, reduction.state.phase)
        val load = reduction.effects.filterIsInstance<FeedEffect.Load>().single()
        assertFalse(load.append)
        assertTrue(load.query.tokens.isEmpty())
    }

    @Test
    fun lastPageDoesNotFabricateMoreWhenNoTokenIsReturned() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhase.LoadingMore,
            sourceTokens = mapOf("tieba" to PageToken("last")),
            hasMore = true,
        )

        val loaded = FeedReducer.reduce(
            state,
            FeedEvent.Loaded(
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
            phase = FeedLoadPhase.Refreshing,
        )
        val reduction = FeedReducer.reduce(
            state,
            FeedEvent.LoadFailed("网络不可用", append = false, offline = true),
        )

        assertEquals(listOf(first), reduction.state.items)
        assertEquals("网络不可用", reduction.state.bannerMessage)
        assertTrue(reduction.state.offline)
        assertEquals(null, reduction.state.errorMessage)
    }

    @Test
    fun emptyFailureBecomesFullPaneError() {
        val state = allSources.copy(items = emptyList(), phase = FeedLoadPhase.Loading)
        val reduction = FeedReducer.reduce(
            state,
            FeedEvent.LoadFailed("加载失败", append = false),
        )

        assertEquals("加载失败", reduction.state.errorMessage)
        assertEquals(FeedLoadPhase.Ready, reduction.state.phase)
        assertEquals(
            ai.saniou.coreui.components.primitives.ThreadEmptyReason.Error,
            reduction.state.emptyReason(),
        )
    }

    @Test
    fun selectionSupportsPlainShiftRangeAndSelectAll() {
        var state = allSources.copy(
            items = listOf(first, second, third),
            phase = FeedLoadPhase.Ready,
        )

        state = FeedReducer.reduce(state, FeedEvent.ToggleSelectionMode).state
        assertTrue(state.selectionMode)

        state = FeedReducer.reduce(state, FeedEvent.ItemClicked(first.id)).state
        assertEquals(setOf(first.id), state.selectedIds)
        assertEquals(first.id, state.selectionAnchorId)

        state = FeedReducer.reduce(
            state,
            FeedEvent.ItemClicked(third.id, range = true),
        ).state
        assertEquals(setOf(first.id, second.id, third.id), state.selectedIds)

        state = FeedReducer.reduce(state, FeedEvent.SelectAll).state
        assertEquals(3, state.selectedIds.size)

        state = FeedReducer.reduce(state, FeedEvent.ClearSelection).state
        assertFalse(state.selectionMode)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun longPressOpensMenuAndNotInterestedHidesThenUndoRestoresPosition() {
        var state = allSources.copy(
            items = listOf(first, second, third),
            phase = FeedLoadPhase.Ready,
        )
        state = FeedReducer.reduce(state, FeedEvent.ItemLongPressed(second.id)).state
        assertEquals(second.id, state.menuItemId)

        val hidden = FeedReducer.reduce(state, FeedEvent.NotInterested(second.id))
        assertEquals(listOf(first, third), hidden.state.items)
        assertEquals(1, hidden.state.hiddenByFilter)
        assertEquals(1, hidden.state.hiddenItems.size)
        assertTrue(hidden.effects.any { it is FeedEffect.PersistNotInterested })
        val notify = hidden.effects.filterIsInstance<FeedEffect.Notify>().single()
        assertEquals(second.id, notify.undoItemId)

        val undone = FeedReducer.reduce(hidden.state, FeedEvent.UndoNotInterested(second.id))
        assertEquals(listOf(first, second, third), undone.state.items)
        assertEquals(0, undone.state.hiddenByFilter)
    }

    @Test
    fun notInterestedIsUnavailableWhenTheDialectDoesNotAdvertiseIt() {
        val plain = FeedSource(
            id = "nmb",
            name = "NMBXD",
            accent = ThreadSource.Nmbxd,
            capabilities = ai.saniou.thread.domain.model.SourceCapabilities(
                supportsFeedAggregation = true,
            ),
        )
        val state = FeedState(
            sources = listOf(plain),
            items = listOf(first),
            phase = FeedLoadPhase.Ready,
        )
        val reduction = FeedReducer.reduce(state, FeedEvent.NotInterested(first.id))

        assertEquals(listOf(first), reduction.state.items)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun searchSubmitAndDismissReloadTheFeed() {
        val state = allSources.copy(phase = FeedLoadPhase.Ready, searchOpen = true)
        val typed = FeedReducer.reduce(state, FeedEvent.SearchQueryChanged("compose")).state
        val submitted = FeedReducer.reduce(typed, FeedEvent.SearchSubmitted)

        assertEquals("compose", submitted.state.appliedQuery)
        assertTrue(submitted.state.items.isEmpty())
        val load = submitted.effects.filterIsInstance<FeedEffect.Load>().single()
        assertEquals("compose", load.query.keyword)

        val dismissed = FeedReducer.reduce(submitted.state, FeedEvent.SearchDismissed)
        assertEquals("", dismissed.state.appliedQuery)
        assertFalse(dismissed.state.searchOpen)
        assertTrue(dismissed.effects.any { it is FeedEffect.Load })
    }

}
