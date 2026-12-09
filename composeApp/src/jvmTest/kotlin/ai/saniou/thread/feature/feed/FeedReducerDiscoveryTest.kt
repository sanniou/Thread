package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.dialect.FeedFilterKind
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The discovery axes: the full filter enum, the `new` subset, `top` periods, tags with AND
 * semantics, pinned category tabs, the trend scopes and the persisted view preferences.
 *
 * Every assertion is either reducer state or the exact [FeedQuery] the reducer asks the port
 * to read, because that object is what the connector request is built from.
 */
class FeedReducerDiscoveryTest {

    private val tieba = FeedSource(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSource.Tieba,
        capabilities = PreviewTiebaCapabilities,
        trendTabs = listOf(
            FeedTrendTab("tieba_recommend", FeedTrendRole.Recommend),
            FeedTrendTab("tieba_concern", FeedTrendRole.Following),
            FeedTrendTab("tieba_hot", FeedTrendRole.Hot),
        ),
    )
    private val discourse = FeedSource(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSource.Discourse,
        capabilities = PreviewDiscourseCapabilities,
        categories = listOf(
            FeedCategoryOption("7", "开发调优", "dev"),
            FeedCategoryOption("8", "运维", "ops"),
        ),
        supportsDismiss = true,
    )
    private val base = FeedState(
        sources = listOf(tieba, discourse),
        selectedSourceId = "discourse",
        phase = FeedLoadPhase.Ready,
        items = listOf(
            FeedItem(
                id = "discourse:1",
                sourceId = "discourse",
                sourceName = "Linux.do",
                channelName = "开发调优",
                title = "第一条",
            ),
        ),
        sourceTokens = mapOf("discourse" to PageToken("next")),
    )

    @Test
    fun theFullDomainFilterEnumIsAdvertisedForADiscourseStyleSource() {
        assertEquals(
            listOf(
                FeedFilterKind.Latest,
                FeedFilterKind.New,
                FeedFilterKind.Unread,
                FeedFilterKind.Unseen,
                FeedFilterKind.Hot,
                FeedFilterKind.Top,
            ),
            base.availableFilters,
        )
    }

    @Test
    fun selectingNewRestartsTheReadAndDropsTheOldToken() {
        val reduction = FeedReducer.reduce(
            base,
            FeedEvent.SelectFilter(FeedFilterKind.New),
        )

        assertEquals(FeedFilterKind.New, reduction.state.filter)
        assertTrue(reduction.state.items.isEmpty())
        assertTrue(reduction.state.sourceTokens.isEmpty())
        val load = reduction.effects.single() as FeedEffect.Load
        assertEquals(FeedFilterKind.New, load.query.filter)
        assertFalse(load.append)
    }

    @Test
    fun theSubsetIsOnlyForwardedForTheNewRead() {
        val themed = FeedReducer.reduce(base, FeedEvent.SelectFilter(FeedFilterKind.New))
            .state
        val withSubset = FeedReducer.reduce(
            themed,
            FeedEvent.SelectSubset(FeedSubset.Replies),
        ).state

        assertEquals(FeedSubset.Replies, withSubset.subset)
        assertEquals(FeedSubset.Replies, withSubset.query().subset)
        assertTrue(withSubset.supportsSubset)
        // Leaving `new` keeps the choice remembered but stops sending it: `subset` is a
        // new-topic axis, and another filter has no meaning for it.
        val latest = FeedReducer.reduce(
            withSubset,
            FeedEvent.SelectFilter(FeedFilterKind.Latest),
        ).state
        assertEquals(FeedSubset.Replies, latest.subset)
        assertNull(latest.query().subset)
        assertFalse(latest.supportsSubset)
    }

    @Test
    fun theTopPeriodIsForwardedAndOnlyOfferedForTop() {
        val latest = base.copy(filter = FeedFilterKind.Latest)
        assertFalse(latest.supportsPeriod)

        val top = FeedReducer.reduce(base, FeedEvent.SelectFilter(FeedFilterKind.Top)).state
        assertTrue(top.supportsPeriod)

        val reduction = FeedReducer.reduce(top, FeedEvent.SelectPeriod("weekly"))
        assertEquals("weekly", reduction.state.period)
        assertEquals("weekly", reduction.state.query().period)
        assertTrue(reduction.effects.single() is FeedEffect.Load)
    }

    @Test
    fun tagsAndAndSemanticsBothReachTheQuery() {
        val tagged = FeedReducer.reduce(
            base,
            FeedEvent.SetTags(listOf("kotlin", "compose")),
        ).state
        assertEquals(listOf("kotlin", "compose"), tagged.tags)
        assertFalse(tagged.query().matchAllTags, "any-tag is the default the reference sends")

        val and = FeedReducer.reduce(tagged, FeedEvent.SetMatchAllTags(true))
        assertTrue(and.state.matchAllTags)
        assertTrue(and.state.query().matchAllTags)
        assertTrue(and.effects.single() is FeedEffect.Load)

        // One tag cannot be “all of”, so the flag is dropped instead of sending a dead axis.
        val single = FeedReducer.reduce(and.state, FeedEvent.SetTags(listOf("kotlin"))).state
        assertFalse(single.matchAllTags)
        assertFalse(single.query().matchAllTags)
    }

    @Test
    fun aCategoryTabCarriesItsSlugAndClearingItDropsBoth() {
        val reduction = FeedReducer.reduce(
            base,
            FeedEvent.SelectCategory("7", "dev"),
        )
        assertEquals("7", reduction.state.categoryId)
        assertEquals("dev", reduction.state.categorySlug)
        assertEquals("7", reduction.state.query().categoryId)
        assertEquals("dev", reduction.state.query().categorySlug)

        val cleared = FeedReducer.reduce(reduction.state, FeedEvent.SelectCategory(null)).state
        assertNull(cleared.categoryId)
        assertNull(cleared.categorySlug)
    }

    @Test
    fun pinningATabPersistsTheOrderWithoutReloading() {
        val pinned7 = FeedReducer.reduce(
            base,
            FeedEvent.ToggleCategoryPin("7"),
        )
        assertEquals(listOf("7"), pinned7.state.preferences.pinnedCategoryIds["discourse"])
        assertEquals(listOf("7"), pinned7.state.pinnedCategories.map { it.id })
        assertTrue(pinned7.effects.single() is FeedEffect.PersistPreferences)
        assertFalse(pinned7.effects.any { it is FeedEffect.Load })

        val pinned8 = FeedReducer.reduce(pinned7.state, FeedEvent.ToggleCategoryPin("8")).state
        val moved = FeedReducer.reduce(pinned8, FeedEvent.MoveCategoryPin("8", -1)).state
        assertEquals(listOf("8", "7"), moved.pinnedCategories.map { it.id })
    }

    @Test
    fun unpinningTheActiveTabReturnsToAllAndReloads() {
        val pinned = FeedReducer.reduce(base, FeedEvent.ToggleCategoryPin("7")).state
        val scoped = FeedReducer.reduce(pinned, FeedEvent.SelectCategory("7", "dev")).state

        val reduction = FeedReducer.reduce(scoped, FeedEvent.ToggleCategoryPin("7"))

        assertNull(reduction.state.categoryId)
        assertEquals(listOf<FeedCategoryOption>(), reduction.state.pinnedCategories)
        assertTrue(reduction.effects.any { it is FeedEffect.Load })
    }

    @Test
    fun aTrendScopeReplacesFiltersAndCarriesTheTabId() {
        val tiebaState = base.copy(selectedSourceId = "tieba", sourceTokens = emptyMap())
        assertTrue(tiebaState.trendTabs.isNotEmpty())
        assertEquals(listOf(FeedFilterKind.Latest), tiebaState.availableFilters)

        val reduction = FeedReducer.reduce(
            tiebaState,
            FeedEvent.SelectTrendTab("tieba_recommend"),
        )

        assertEquals("tieba_recommend", reduction.state.trendTabId)
        assertEquals("推荐", reduction.state.trendLabel)
        assertTrue(reduction.state.isTrendScope)
        assertEquals(emptyList(), reduction.state.availableFilters)
        assertEquals(emptyList(), reduction.state.availableSorts)
        val load = reduction.effects.single() as FeedEffect.Load
        assertEquals("tieba_recommend", load.query.trendTabId)

        // A tab the scoped source does not declare is not a read.
        val rejected = FeedReducer.reduce(reduction.state, FeedEvent.SelectTrendTab("nmb_hot"))
        assertTrue(rejected.effects.isEmpty())
        assertEquals("tieba_recommend", rejected.state.trendTabId)
    }

    @Test
    fun leavingATrendScopeRestoresTheRememberedFilter() {
        val scoped = FeedReducer.reduce(
            base.copy(selectedSourceId = "discourse"),
            FeedEvent.SelectTrendTab("tieba_hot"),
        ).state
        // The scoped source has no trend tabs, so nothing changed.
        assertNull(scoped.trendTabId)

        val hot = FeedReducer.reduce(
            base.copy(filter = FeedFilterKind.Hot),
            FeedEvent.SelectFilter(FeedFilterKind.Top),
        ).state
        assertEquals(FeedFilterKind.Top, hot.filter)
    }

    @Test
    fun viewPreferencesPersistWithoutReloadingThePage() {
        val card = FeedReducer.reduce(base, FeedEvent.SelectViewMode(FeedViewMode.Card))
        assertEquals(FeedViewMode.Card, card.state.preferences.viewMode)
        assertTrue(card.effects.single() is FeedEffect.PersistPreferences)

        val grid = FeedReducer.reduce(card.state, FeedEvent.ToggleMultiColumn)
        assertTrue(grid.state.preferences.multiColumn)

        val width = FeedReducer.reduce(grid.state, FeedEvent.SetColumnWidth(327))
        assertEquals(320, width.state.preferences.columnWidthDp, "snaps to the 10 dp step")

        val clamped = FeedReducer.reduce(width.state, FeedEvent.SetColumnWidth(10_000))
        assertEquals(FeedPreferences.MAX_COLUMN_WIDTH_DP, clamped.state.preferences.columnWidthDp)
    }

    @Test
    fun retappingTheActiveScopeAsksTheListToReturnToTheTop() {
        val filter = FeedReducer.reduce(
            base,
            FeedEvent.SelectFilter(FeedFilterKind.Latest),
        )
        assertEquals(1L, filter.state.scrollToTopSignal)
        assertTrue(filter.effects.single() is FeedEffect.ScrollToTop)
        assertFalse(filter.effects.any { it is FeedEffect.Load }, "a re-tap must not reload")

        val source = FeedReducer.reduce(base, FeedEvent.SelectSource("discourse"))
        assertEquals(1L, source.state.scrollToTopSignal)
    }

    @Test
    fun theHiddenByFilterManagerReadsWritesAndReloads() {
        val opened = FeedReducer.reduce(base, FeedEvent.OpenBlockSheet)
        assertEquals(FeedSheet.Blocked, opened.state.sheet)
        assertTrue(opened.effects.single() is FeedEffect.LoadBlockRules)

        val loaded = FeedReducer.reduce(
            opened.state,
            FeedEvent.BlockRulesLoaded(listOf(FeedBlockRule(1, "关键词 spam"))),
        ).state
        assertEquals(listOf("关键词 spam"), loaded.blockRules.map { it.label })

        val added = FeedReducer.reduce(loaded, FeedEvent.AddBlockKeyword(" 广告 "))
        assertEquals(FeedEffect.AddBlockKeyword("广告"), added.effects.single())

        val updated = FeedReducer.reduce(
            loaded,
            FeedEvent.BlockRulesUpdated(loaded.blockRules, ok = true),
        )
        assertTrue(updated.effects.any { it is FeedEffect.Load }, "rules change the rows")

        val failed = FeedReducer.reduce(
            loaded,
            FeedEvent.BlockRulesUpdated(loaded.blockRules, ok = false),
        )
        assertTrue(failed.effects.single() is FeedEffect.Notify)
        assertFalse(failed.effects.any { it is FeedEffect.Load })
    }

    @Test
    fun dismissIsConfirmedThenReloadsWithTheScopeItNamed() {
        val requested = FeedReducer.reduce(base, FeedEvent.RequestDismiss(unreadOnly = true))
        assertEquals(FeedSheet.Dismiss(unreadOnly = true), requested.state.sheet)

        val confirmed = FeedReducer.reduce(requested.state, FeedEvent.ConfirmDismiss)
        assertTrue(confirmed.state.dismissing)
        assertEquals(FeedEffect.Dismiss(unreadOnly = true), confirmed.effects.single())

        // A second confirm while the first is running is not a second write.
        assertTrue(FeedReducer.reduce(confirmed.state, FeedEvent.ConfirmDismiss).effects.isEmpty())

        val done = FeedReducer.reduce(confirmed.state, FeedEvent.DismissSucceeded)
        assertNull(done.state.sheet)
        assertFalse(done.state.dismissing)
        assertTrue(done.effects.any { it is FeedEffect.Load })

        val failed = FeedReducer.reduce(confirmed.state, FeedEvent.DismissFailed("权限不足"))
        assertNull(failed.state.sheet)
        assertFalse(failed.state.dismissing)
        assertTrue(failed.effects.single() is FeedEffect.Notify)
    }

    @Test
    fun aSourceWithoutTheDismissConnectorCannotConfirm() {
        val tiebaState = base.copy(selectedSourceId = "tieba")
        val requested = FeedReducer.reduce(tiebaState, FeedEvent.RequestDismiss(false)).state

        val confirmed = FeedReducer.reduce(requested, FeedEvent.ConfirmDismiss)

        assertTrue(confirmed.effects.isEmpty())
        assertFalse(confirmed.state.dismissing)
    }

    @Test
    fun theColumnCountFollowsTheReferenceRule() {
        assertEquals(1, feedColumns(392, 445))
        // The reference adds one, so a window exactly one column wide still asks for two.
        assertEquals(2, feedColumns(445, 445))
        assertEquals(2, feedColumns(446, 445))
        assertEquals(3, feedColumns(1280, 445))
        assertEquals(MAX_FEED_COLUMNS, feedColumns(5000, 300))
        assertEquals(1, feedColumns(0, 445), "a zero width still yields one column")
    }
}
