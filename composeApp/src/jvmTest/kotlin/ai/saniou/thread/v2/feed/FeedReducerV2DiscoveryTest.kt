package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The discovery axes: the full filter enum, the `new` subset, `top` periods, tags with AND
 * semantics, pinned category tabs, the trend scopes and the persisted view preferences.
 *
 * Every assertion is either reducer state or the exact [FeedQueryV2] the reducer asks the port
 * to read, because that object is what the connector request is built from.
 */
class FeedReducerV2DiscoveryTest {

    private val tieba = FeedSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
        capabilities = PreviewTiebaCapabilities,
        trendTabs = listOf(
            FeedTrendTabV2("tieba_recommend", FeedTrendRoleV2.Recommend),
            FeedTrendTabV2("tieba_concern", FeedTrendRoleV2.Following),
            FeedTrendTabV2("tieba_hot", FeedTrendRoleV2.Hot),
        ),
    )
    private val discourse = FeedSourceV2(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSourceV2.Discourse,
        capabilities = PreviewDiscourseCapabilities,
        categories = listOf(
            FeedCategoryOptionV2("7", "开发调优", "dev"),
            FeedCategoryOptionV2("8", "运维", "ops"),
        ),
        supportsDismiss = true,
    )
    private val base = FeedStateV2(
        sources = listOf(tieba, discourse),
        selectedSourceId = "discourse",
        phase = FeedLoadPhaseV2.Ready,
        items = listOf(
            FeedItemV2(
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
                FeedFilterKindV2.Latest,
                FeedFilterKindV2.New,
                FeedFilterKindV2.Unread,
                FeedFilterKindV2.Unseen,
                FeedFilterKindV2.Hot,
                FeedFilterKindV2.Top,
            ),
            base.availableFilters,
        )
    }

    @Test
    fun selectingNewRestartsTheReadAndDropsTheOldToken() {
        val reduction = FeedReducerV2.reduce(
            base,
            FeedEventV2.SelectFilter(FeedFilterKindV2.New),
        )

        assertEquals(FeedFilterKindV2.New, reduction.state.filter)
        assertTrue(reduction.state.items.isEmpty())
        assertTrue(reduction.state.sourceTokens.isEmpty())
        val load = reduction.effects.single() as FeedEffectV2.Load
        assertEquals(FeedFilterKindV2.New, load.query.filter)
        assertFalse(load.append)
    }

    @Test
    fun theSubsetIsOnlyForwardedForTheNewRead() {
        val themed = FeedReducerV2.reduce(base, FeedEventV2.SelectFilter(FeedFilterKindV2.New))
            .state
        val withSubset = FeedReducerV2.reduce(
            themed,
            FeedEventV2.SelectSubset(FeedSubsetV2.Replies),
        ).state

        assertEquals(FeedSubsetV2.Replies, withSubset.subset)
        assertEquals(FeedSubsetV2.Replies, withSubset.query().subset)
        assertTrue(withSubset.supportsSubset)
        // Leaving `new` keeps the choice remembered but stops sending it: `subset` is a
        // new-topic axis, and another filter has no meaning for it.
        val latest = FeedReducerV2.reduce(
            withSubset,
            FeedEventV2.SelectFilter(FeedFilterKindV2.Latest),
        ).state
        assertEquals(FeedSubsetV2.Replies, latest.subset)
        assertNull(latest.query().subset)
        assertFalse(latest.supportsSubset)
    }

    @Test
    fun theTopPeriodIsForwardedAndOnlyOfferedForTop() {
        val latest = base.copy(filter = FeedFilterKindV2.Latest)
        assertFalse(latest.supportsPeriod)

        val top = FeedReducerV2.reduce(base, FeedEventV2.SelectFilter(FeedFilterKindV2.Top)).state
        assertTrue(top.supportsPeriod)

        val reduction = FeedReducerV2.reduce(top, FeedEventV2.SelectPeriod("weekly"))
        assertEquals("weekly", reduction.state.period)
        assertEquals("weekly", reduction.state.query().period)
        assertTrue(reduction.effects.single() is FeedEffectV2.Load)
    }

    @Test
    fun tagsAndAndSemanticsBothReachTheQuery() {
        val tagged = FeedReducerV2.reduce(
            base,
            FeedEventV2.SetTags(listOf("kotlin", "compose")),
        ).state
        assertEquals(listOf("kotlin", "compose"), tagged.tags)
        assertFalse(tagged.query().matchAllTags, "any-tag is the default the reference sends")

        val and = FeedReducerV2.reduce(tagged, FeedEventV2.SetMatchAllTags(true))
        assertTrue(and.state.matchAllTags)
        assertTrue(and.state.query().matchAllTags)
        assertTrue(and.effects.single() is FeedEffectV2.Load)

        // One tag cannot be “all of”, so the flag is dropped instead of sending a dead axis.
        val single = FeedReducerV2.reduce(and.state, FeedEventV2.SetTags(listOf("kotlin"))).state
        assertFalse(single.matchAllTags)
        assertFalse(single.query().matchAllTags)
    }

    @Test
    fun aCategoryTabCarriesItsSlugAndClearingItDropsBoth() {
        val reduction = FeedReducerV2.reduce(
            base,
            FeedEventV2.SelectCategory("7", "dev"),
        )
        assertEquals("7", reduction.state.categoryId)
        assertEquals("dev", reduction.state.categorySlug)
        assertEquals("7", reduction.state.query().categoryId)
        assertEquals("dev", reduction.state.query().categorySlug)

        val cleared = FeedReducerV2.reduce(reduction.state, FeedEventV2.SelectCategory(null)).state
        assertNull(cleared.categoryId)
        assertNull(cleared.categorySlug)
    }

    @Test
    fun pinningATabPersistsTheOrderWithoutReloading() {
        val pinned7 = FeedReducerV2.reduce(
            base,
            FeedEventV2.ToggleCategoryPin("7"),
        )
        assertEquals(listOf("7"), pinned7.state.preferences.pinnedCategoryIds["discourse"])
        assertEquals(listOf("7"), pinned7.state.pinnedCategories.map { it.id })
        assertTrue(pinned7.effects.single() is FeedEffectV2.PersistPreferences)
        assertFalse(pinned7.effects.any { it is FeedEffectV2.Load })

        val pinned8 = FeedReducerV2.reduce(pinned7.state, FeedEventV2.ToggleCategoryPin("8")).state
        val moved = FeedReducerV2.reduce(pinned8, FeedEventV2.MoveCategoryPin("8", -1)).state
        assertEquals(listOf("8", "7"), moved.pinnedCategories.map { it.id })
    }

    @Test
    fun unpinningTheActiveTabReturnsToAllAndReloads() {
        val pinned = FeedReducerV2.reduce(base, FeedEventV2.ToggleCategoryPin("7")).state
        val scoped = FeedReducerV2.reduce(pinned, FeedEventV2.SelectCategory("7", "dev")).state

        val reduction = FeedReducerV2.reduce(scoped, FeedEventV2.ToggleCategoryPin("7"))

        assertNull(reduction.state.categoryId)
        assertEquals(listOf<FeedCategoryOptionV2>(), reduction.state.pinnedCategories)
        assertTrue(reduction.effects.any { it is FeedEffectV2.Load })
    }

    @Test
    fun aTrendScopeReplacesFiltersAndCarriesTheTabId() {
        val tiebaState = base.copy(selectedSourceId = "tieba", sourceTokens = emptyMap())
        assertTrue(tiebaState.trendTabs.isNotEmpty())
        assertEquals(listOf(FeedFilterKindV2.Latest), tiebaState.availableFilters)

        val reduction = FeedReducerV2.reduce(
            tiebaState,
            FeedEventV2.SelectTrendTab("tieba_recommend"),
        )

        assertEquals("tieba_recommend", reduction.state.trendTabId)
        assertEquals("推荐", reduction.state.trendLabel)
        assertTrue(reduction.state.isTrendScope)
        assertEquals(emptyList(), reduction.state.availableFilters)
        assertEquals(emptyList(), reduction.state.availableSorts)
        val load = reduction.effects.single() as FeedEffectV2.Load
        assertEquals("tieba_recommend", load.query.trendTabId)

        // A tab the scoped source does not declare is not a read.
        val rejected = FeedReducerV2.reduce(reduction.state, FeedEventV2.SelectTrendTab("nmb_hot"))
        assertTrue(rejected.effects.isEmpty())
        assertEquals("tieba_recommend", rejected.state.trendTabId)
    }

    @Test
    fun leavingATrendScopeRestoresTheRememberedFilter() {
        val scoped = FeedReducerV2.reduce(
            base.copy(selectedSourceId = "discourse"),
            FeedEventV2.SelectTrendTab("tieba_hot"),
        ).state
        // The scoped source has no trend tabs, so nothing changed.
        assertNull(scoped.trendTabId)

        val hot = FeedReducerV2.reduce(
            base.copy(filter = FeedFilterKindV2.Hot),
            FeedEventV2.SelectFilter(FeedFilterKindV2.Top),
        ).state
        assertEquals(FeedFilterKindV2.Top, hot.filter)
    }

    @Test
    fun viewPreferencesPersistWithoutReloadingThePage() {
        val card = FeedReducerV2.reduce(base, FeedEventV2.SelectViewMode(FeedViewModeV2.Card))
        assertEquals(FeedViewModeV2.Card, card.state.preferences.viewMode)
        assertTrue(card.effects.single() is FeedEffectV2.PersistPreferences)

        val grid = FeedReducerV2.reduce(card.state, FeedEventV2.ToggleMultiColumn)
        assertTrue(grid.state.preferences.multiColumn)

        val width = FeedReducerV2.reduce(grid.state, FeedEventV2.SetColumnWidth(327))
        assertEquals(320, width.state.preferences.columnWidthDp, "snaps to the 10 dp step")

        val clamped = FeedReducerV2.reduce(width.state, FeedEventV2.SetColumnWidth(10_000))
        assertEquals(FeedPreferencesV2.MAX_COLUMN_WIDTH_DP, clamped.state.preferences.columnWidthDp)
    }

    @Test
    fun retappingTheActiveScopeAsksTheListToReturnToTheTop() {
        val filter = FeedReducerV2.reduce(
            base,
            FeedEventV2.SelectFilter(FeedFilterKindV2.Latest),
        )
        assertEquals(1L, filter.state.scrollToTopSignal)
        assertTrue(filter.effects.single() is FeedEffectV2.ScrollToTop)
        assertFalse(filter.effects.any { it is FeedEffectV2.Load }, "a re-tap must not reload")

        val source = FeedReducerV2.reduce(base, FeedEventV2.SelectSource("discourse"))
        assertEquals(1L, source.state.scrollToTopSignal)
    }

    @Test
    fun theHiddenByFilterManagerReadsWritesAndReloads() {
        val opened = FeedReducerV2.reduce(base, FeedEventV2.OpenBlockSheet)
        assertEquals(FeedSheetV2.Blocked, opened.state.sheet)
        assertTrue(opened.effects.single() is FeedEffectV2.LoadBlockRules)

        val loaded = FeedReducerV2.reduce(
            opened.state,
            FeedEventV2.BlockRulesLoaded(listOf(FeedBlockRuleV2(1, "关键词 spam"))),
        ).state
        assertEquals(listOf("关键词 spam"), loaded.blockRules.map { it.label })

        val added = FeedReducerV2.reduce(loaded, FeedEventV2.AddBlockKeyword(" 广告 "))
        assertEquals(FeedEffectV2.AddBlockKeyword("广告"), added.effects.single())

        val updated = FeedReducerV2.reduce(
            loaded,
            FeedEventV2.BlockRulesUpdated(loaded.blockRules, ok = true),
        )
        assertTrue(updated.effects.any { it is FeedEffectV2.Load }, "rules change the rows")

        val failed = FeedReducerV2.reduce(
            loaded,
            FeedEventV2.BlockRulesUpdated(loaded.blockRules, ok = false),
        )
        assertTrue(failed.effects.single() is FeedEffectV2.Notify)
        assertFalse(failed.effects.any { it is FeedEffectV2.Load })
    }

    @Test
    fun dismissIsConfirmedThenReloadsWithTheScopeItNamed() {
        val requested = FeedReducerV2.reduce(base, FeedEventV2.RequestDismiss(unreadOnly = true))
        assertEquals(FeedSheetV2.Dismiss(unreadOnly = true), requested.state.sheet)

        val confirmed = FeedReducerV2.reduce(requested.state, FeedEventV2.ConfirmDismiss)
        assertTrue(confirmed.state.dismissing)
        assertEquals(FeedEffectV2.Dismiss(unreadOnly = true), confirmed.effects.single())

        // A second confirm while the first is running is not a second write.
        assertTrue(FeedReducerV2.reduce(confirmed.state, FeedEventV2.ConfirmDismiss).effects.isEmpty())

        val done = FeedReducerV2.reduce(confirmed.state, FeedEventV2.DismissSucceeded)
        assertNull(done.state.sheet)
        assertFalse(done.state.dismissing)
        assertTrue(done.effects.any { it is FeedEffectV2.Load })

        val failed = FeedReducerV2.reduce(confirmed.state, FeedEventV2.DismissFailed("权限不足"))
        assertNull(failed.state.sheet)
        assertFalse(failed.state.dismissing)
        assertTrue(failed.effects.single() is FeedEffectV2.Notify)
    }

    @Test
    fun aSourceWithoutTheDismissConnectorCannotConfirm() {
        val tiebaState = base.copy(selectedSourceId = "tieba")
        val requested = FeedReducerV2.reduce(tiebaState, FeedEventV2.RequestDismiss(false)).state

        val confirmed = FeedReducerV2.reduce(requested, FeedEventV2.ConfirmDismiss)

        assertTrue(confirmed.effects.isEmpty())
        assertFalse(confirmed.state.dismissing)
    }

    @Test
    fun theColumnCountFollowsTheReferenceRule() {
        assertEquals(1, feedColumnsV2(392, 445))
        // The reference adds one, so a window exactly one column wide still asks for two.
        assertEquals(2, feedColumnsV2(445, 445))
        assertEquals(2, feedColumnsV2(446, 445))
        assertEquals(3, feedColumnsV2(1280, 445))
        assertEquals(MAX_FEED_COLUMNS, feedColumnsV2(5000, 300))
        assertEquals(1, feedColumnsV2(0, 445), "a zero width still yields one column")
    }
}
