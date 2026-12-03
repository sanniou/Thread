package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertEquals(
            listOf(FeedFilterKindV2.Latest, FeedFilterKindV2.Following),
            tiebaState.availableFilters,
        )
        assertEquals(listOf(FeedSortV2.LatestActivity), tiebaState.availableSorts)

        val discourseState = allSources.copy(selectedSourceId = "discourse")
        assertTrue(FeedFilterKindV2.Hot in discourseState.availableFilters)
        assertTrue(FeedFilterKindV2.Unread in discourseState.availableFilters)
        assertTrue(FeedSortV2.Created in discourseState.availableSorts)
    }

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
            page = 2,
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
        assertEquals(0, load.query.page)
        assertEquals(FeedFilterKindV2.Unread, load.query.filter)
    }

    @Test
    fun refreshKeepsRowsAndOffersNewItemsPill() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Ready,
            page = 0,
        )
        val refreshing = FeedReducerV2.reduce(state, FeedEventV2.Refresh).state
        assertEquals(FeedLoadPhaseV2.Refreshing, refreshing.phase)
        assertEquals(listOf(first), refreshing.items)

        val loaded = FeedReducerV2.reduce(
            refreshing,
            FeedEventV2.Loaded(
                page = 0,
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
    }

    @Test
    fun appendDeduplicatesAndReportsHasMore() {
        val state = allSources.copy(items = listOf(first), phase = FeedLoadPhaseV2.LoadingMore, page = 0)
        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.Loaded(page = 1, items = listOf(first, second), hasMore = false),
        )

        assertEquals(listOf(first, second), reduction.state.items)
        assertFalse(reduction.state.hasMore)
        assertEquals(FeedLoadPhaseV2.Ready, reduction.state.phase)
    }

    @Test
    fun loadFailureKeepsCachedRowsAsInlineBanner() {
        val state = allSources.copy(
            items = listOf(first),
            phase = FeedLoadPhaseV2.Refreshing,
            page = 0,
        )
        val reduction = FeedReducerV2.reduce(
            state,
            FeedEventV2.LoadFailed("网络不可用", page = 0, offline = true),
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
            FeedEventV2.LoadFailed("加载失败", page = 0),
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
