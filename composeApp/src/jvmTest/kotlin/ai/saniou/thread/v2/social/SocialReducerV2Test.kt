package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure reducer: source scope, offset paging, sync outcomes and real interactions. */
class SocialReducerV2Test {

    private val mastodon = SocialSourceV2(SOCIAL_SOURCE_ID, "Mastodon 实例")
    private val another = SocialSourceV2("another", "另一个实例")

    private fun loadedState(
        items: List<SocialPostV2> = listOf(testSocialPostV2()),
        nextToken: PageToken? = PageToken("next-token"),
    ): SocialStateV2 = SocialReducerV2.reduce(
        SocialStateV2().copy(
            sources = listOf(mastodon, another),
            phase = SocialLoadPhaseV2.Loading,
        ),
        SocialEventV2.Loaded(items = items, nextToken = nextToken),
    ).state

    @Test
    fun sourcesLoadedWithNoRowsAsksForTheFirstCachePage() {
        val reduction = SocialReducerV2.reduce(
            SocialStateV2(),
            SocialEventV2.SourcesLoaded(listOf(mastodon, another)),
        )

        assertEquals(listOf(mastodon, another), reduction.state.sources)
        assertEquals(
            listOf(SocialEffectV2.Load(SocialQueryV2(), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun sourcesWithoutAnySocialSourceAreAnHonestEmptyState() {
        val reduction = SocialReducerV2.reduce(
            SocialStateV2(),
            SocialEventV2.SourcesLoaded(emptyList()),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(SocialLoadPhaseV2.Ready, reduction.state.phase)
        assertFalse(reduction.state.hasMore)
        assertEquals(ThreadEmptyReasonV2.NoContent, reduction.state.emptyReason())
    }

    @Test
    fun loadedPageDrivesRowsTokenAndMoreFlag() {
        val rows = listOf(testSocialPostV2(id = "a"), testSocialPostV2(id = "b"))
        val token = PageToken("page-2")
        val state = SocialReducerV2.reduce(
            SocialStateV2(sources = listOf(mastodon)),
            SocialEventV2.Loaded(items = rows, nextToken = token, totalItems = 7),
        ).state

        assertEquals(rows, state.items)
        assertEquals(token, state.nextToken)
        assertTrue(state.hasMore)
        assertEquals(7L, state.totalItems)
        assertEquals(SocialLoadPhaseV2.Ready, state.phase)
        assertNull(state.emptyReason())
    }

    @Test
    fun aPageWithoutATokenEndsTheWalkEvenWhenItWasFull() {
        val rows = listOf(testSocialPostV2(id = "a"), testSocialPostV2(id = "b"))
        val state = SocialReducerV2.reduce(
            SocialStateV2(sources = listOf(mastodon)),
            SocialEventV2.Loaded(items = rows, nextToken = null),
        ).state

        assertNull(state.nextToken)
        assertFalse(state.hasMore, "hasMore comes from the token, never from a full page")
    }

    @Test
    fun loadMoreAsksForThePageAfterTheReturnedToken() {
        val token = PageToken("after-last-row")
        val state = loadedState(nextToken = token)
        val reduction = SocialReducerV2.reduce(state, SocialEventV2.LoadMore)

        assertEquals(SocialLoadPhaseV2.LoadingMore, reduction.state.phase)
        assertEquals(
            listOf(
                SocialEffectV2.Sync(
                    query = SocialQueryV2(anchor = PageAnchor.After(token)),
                    older = true,
                    append = true,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun loadMoreIsIgnoredWhenTheCacheSaysThereIsNothingOlderOrAPageIsInFlight() {
        assertTrue(
            SocialReducerV2.reduce(
                loadedState(nextToken = null),
                SocialEventV2.LoadMore,
            ).effects.isEmpty(),
        )
        assertTrue(
            SocialReducerV2.reduce(
                loadedState().copy(phase = SocialLoadPhaseV2.Refreshing),
                SocialEventV2.LoadMore,
            ).effects.isEmpty(),
        )
    }

    @Test
    fun appendedPageMergesByIdWithoutDuplicatingTheAlreadyLoadedRow() {
        val first = testSocialPostV2(id = "a")
        val second = testSocialPostV2(id = "b")
        val state = loadedState(items = listOf(first))

        val appended = SocialReducerV2.reduce(
            state,
            SocialEventV2.Loaded(
                items = listOf(first, second),
                nextToken = null,
                append = true,
            ),
        ).state

        assertEquals(listOf("a", "b"), appended.items.map { it.id })
        assertFalse(appended.hasMore)
        assertNull(appended.nextToken)
    }

    @Test
    fun anAppendFailureKeepsTheTokenSoRetryRequestsTheSamePage() {
        val token = PageToken("same-page")
        val failed = SocialReducerV2.reduce(
            loadedState(nextToken = token),
            SocialEventV2.LoadFailed("网络不可用", append = true),
        ).state

        assertEquals(token, failed.nextToken)
        assertTrue(failed.hasMore, "a failed append keeps the token for a retry")
        assertEquals("网络不可用", failed.loadMoreError)
        assertEquals(1, failed.items.size)

        val retry = SocialReducerV2.reduce(failed, SocialEventV2.LoadMore)
        assertEquals(
            listOf(
                SocialEffectV2.Sync(
                    query = SocialQueryV2(anchor = PageAnchor.After(token)),
                    older = true,
                    append = true,
                ),
            ),
            retry.effects,
        )
    }

    @Test
    fun aStaleAppendTokenRestartsTheFirstPageOnce() {
        val stale = SocialReducerV2.reduce(
            loadedState(nextToken = PageToken("stale")),
            SocialEventV2.LoadFailed("token is stale", append = true, staleToken = true),
        )

        assertNull(stale.state.nextToken)
        assertFalse(stale.state.hasMore)
        assertEquals(SocialLoadPhaseV2.Refreshing, stale.state.phase)
        assertEquals(
            listOf(SocialEffectV2.Load(SocialQueryV2(), append = false)),
            stale.effects,
        )

        // A stale answer to that restart is a normal first-page failure, not
        // another restart: the reducer cannot loop.
        val again = SocialReducerV2.reduce(
            stale.state,
            SocialEventV2.LoadFailed("token is stale", append = false, staleToken = true),
        )
        assertTrue(again.effects.isEmpty())
        assertEquals(SocialLoadPhaseV2.Ready, again.state.phase)
        assertEquals("token is stale", again.state.bannerMessage)
    }

    @Test
    fun selectingASourceResetsTheWindowAndReadsThatScope() {
        val reduction = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.SelectSource(SOCIAL_SOURCE_ID),
        )

        assertTrue(reduction.state.items.isEmpty())
        assertEquals(SOCIAL_SOURCE_ID, reduction.state.selectedSourceId)
        assertEquals(SocialLoadPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(SocialEffectV2.Load(SocialQueryV2(sourceId = SOCIAL_SOURCE_ID), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun selectingTheSameSourceIsANoOp() {
        val state = loadedState().copy(selectedSourceId = SOCIAL_SOURCE_ID)
        assertTrue(SocialReducerV2.reduce(state, SocialEventV2.SelectSource(SOCIAL_SOURCE_ID)).effects.isEmpty())
    }

    @Test
    fun reloadingSourcesAfterAManagementChangeReReadsTheVisibleScope() {
        val state = loadedState().copy(selectedSourceId = SOCIAL_SOURCE_ID)

        val reduction = SocialReducerV2.reduce(
            state,
            SocialEventV2.SourcesLoaded(listOf(mastodon, another), reloadTimeline = true),
        )

        assertTrue(reduction.state.items.isEmpty())
        assertEquals(SocialLoadPhaseV2.Loading, reduction.state.phase)
        assertEquals(SOCIAL_SOURCE_ID, reduction.state.selectedSourceId)
        assertEquals(
            listOf(SocialEffectV2.Load(SocialQueryV2(sourceId = SOCIAL_SOURCE_ID), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun aRemovedOrDisabledSelectedSourceFallsBackToAllSourcesAndReloads() {
        val state = loadedState().copy(selectedSourceId = SOCIAL_SOURCE_ID)

        val reduction = SocialReducerV2.reduce(
            state,
            SocialEventV2.SourcesLoaded(listOf(another)),
        )

        assertNull(reduction.state.selectedSourceId)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(
            listOf(SocialEffectV2.Load(SocialQueryV2(sourceId = null), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun reloadSourcesKeepsTheWindowUntilTheEnabledListArrives() {
        val state = loadedState()

        val reduction = SocialReducerV2.reduce(state, SocialEventV2.ReloadSources)

        assertEquals(state.items, reduction.state.items)
        assertEquals(
            listOf(SocialEffectV2.LoadSources(reloadTimeline = true)),
            reduction.effects,
        )
    }

    @Test
    fun refreshKeepsRowsOnScreenWhileTheConnectorRuns() {
        val reduction = SocialReducerV2.reduce(loadedState(), SocialEventV2.Refresh)

        assertEquals(SocialLoadPhaseV2.Refreshing, reduction.state.phase)
        assertEquals(1, reduction.state.items.size)
        assertEquals(
            listOf(SocialEffectV2.Sync(SocialQueryV2(), older = false, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun aSyncFailureOverLoadedRowsBecomesABannerAndKeepsTheRows() {
        val state = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.SyncFailed("网络不可用", offline = true),
        ).state

        assertEquals("网络不可用", state.bannerMessage)
        assertNull(state.errorMessage)
        assertEquals(1, state.items.size)
        assertTrue(state.offline)
        assertEquals(SocialLoadPhaseV2.Ready, state.phase)
    }

    @Test
    fun aSyncFailureWithNothingLoadedBecomesTheErrorPane() {
        val state = SocialReducerV2.reduce(
            SocialStateV2(sources = listOf(mastodon)),
            SocialEventV2.SyncFailed("网络不可用", offline = true),
        ).state

        assertEquals("网络不可用", state.errorMessage)
        assertTrue(state.items.isEmpty())
        assertEquals(ThreadEmptyReasonV2.Error, state.emptyReason())
    }

    @Test
    fun perSourceFailuresAreReportedWithTheirNamesAndKeepTheOtherSourcesRows() {
        val state = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.Synced(
                refreshedSourceIds = setOf(SOCIAL_SOURCE_ID),
                failures = listOf(
                    SocialSourceFailureV2("another", "另一个实例", "token 已过期"),
                ),
            ),
        ).state

        assertEquals(1, state.sourceFailures.size)
        assertEquals("另一个实例", state.failedSourceNames)
        assertFalse(state.offline)
        assertEquals("1 个来源已更新 · 1 个失败", state.lastSyncLabel)
        assertTrue(state.showsSourceFailures)
    }

    @Test
    fun aSyncWhereEverySourceFailedMarksTheRowsAsCached() {
        val state = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.Synced(
                failures = listOf(SocialSourceFailureV2("another", "另一个实例", "超时")),
            ),
        ).state

        assertTrue(state.offline)
    }

    @Test
    fun dismissingTheBannerHidesFailuresButKeepsRows() {
        val state = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.Synced(
                failures = listOf(SocialSourceFailureV2("another", "另一个实例", "超时")),
            ),
        ).state
        val dismissed = SocialReducerV2.reduce(state, SocialEventV2.DismissBanner).state

        assertFalse(dismissed.showsSourceFailures)
        assertEquals(1, dismissed.items.size)
    }

    @Test
    fun aPermittedInteractionTogglesOptimisticallyAndPersistsOnce() {
        val reduction = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.ToggleInteraction("post-1", SocialInteraction.LIKE),
        )

        val item = reduction.state.items.single()
        assertTrue(item.active(SocialInteraction.LIKE))
        assertEquals(4, item.count(SocialInteraction.LIKE))
        assertTrue(reduction.state.isPending("post-1", SocialInteraction.LIKE))
        assertEquals(1, reduction.effects.size)
        val effect = reduction.effects.single() as SocialEffectV2.PersistInteraction
        assertEquals("post-1", effect.item.id)
        assertEquals(SocialInteraction.LIKE, effect.interaction)
        assertTrue(effect.enabled)
    }

    @Test
    fun aSecondInteractionOnAPostWithOneInFlightIsIgnored() {
        val pending = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.ToggleInteraction("post-1", SocialInteraction.LIKE),
        ).state

        val second = SocialReducerV2.reduce(
            pending,
            SocialEventV2.ToggleInteraction("post-1", SocialInteraction.REPOST),
        )
        assertTrue(second.effects.isEmpty())
        assertEquals(pending, second.state)
    }

    @Test
    fun interactionsThePostDoesNotPermitAreNeverSent() {
        val state = loadedState(
            items = listOf(
                testSocialPostV2(
                    permitted = setOf(SocialInteraction.LIKE),
                    counts = mapOf(SocialInteraction.LIKE to 1),
                ),
            ),
        )

        val reduction = SocialReducerV2.reduce(
            state,
            SocialEventV2.ToggleInteraction("post-1", SocialInteraction.REPOST),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(state, reduction.state)
    }

    @Test
    fun onlyInteractionsTheRepositoryCanExecuteBecomeButtons() {
        val item = testSocialPostV2(
            permitted = setOf(
                SocialInteraction.LIKE,
                SocialInteraction.REPLY,
                SocialInteraction.SHARE,
            ),
        )

        assertEquals(listOf(SocialInteraction.LIKE), item.actions)
    }

    @Test
    fun aFailedInteractionRollsBackToTheExactPreviousCounts() {
        val pending = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.ToggleInteraction("post-1", SocialInteraction.LIKE),
        ).state

        val failed = SocialReducerV2.reduce(
            pending,
            SocialEventV2.InteractionFailed("post-1", SocialInteraction.LIKE, "服务器拒绝了这次操作"),
        ).state

        val item = failed.items.single()
        assertFalse(item.active(SocialInteraction.LIKE))
        assertEquals(3, item.count(SocialInteraction.LIKE))
        assertFalse(failed.isPending("post-1", SocialInteraction.LIKE))
        assertEquals("服务器拒绝了这次操作", failed.notice)
    }

    @Test
    fun aSucceededInteractionUsesTheServerCounts() {
        val pending = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.ToggleInteraction("post-1", SocialInteraction.LIKE),
        ).state
        val server = testSocialPostV2(
            counts = mapOf(
                SocialInteraction.LIKE to 9,
                SocialInteraction.REPOST to 1,
            ),
            active = setOf(SocialInteraction.LIKE),
        )

        val succeeded = SocialReducerV2.reduce(
            pending,
            SocialEventV2.InteractionSucceeded(server),
        ).state

        assertEquals(9, succeeded.items.single().count(SocialInteraction.LIKE))
        assertFalse(succeeded.isPending("post-1", SocialInteraction.LIKE))
    }

    @Test
    fun openOriginalCopiesAndSharesOnlyExistWhenThePostHasALink() {
        val linked = loadedState()
        assertEquals(
            listOf(SocialEffectV2.OpenExternal("https://social.example/@jia/post-1")),
            SocialReducerV2.reduce(linked, SocialEventV2.OpenOriginal("post-1")).effects,
        )
        assertEquals(
            listOf(SocialEffectV2.CopyToClipboard("https://social.example/@jia/post-1")),
            SocialReducerV2.reduce(linked, SocialEventV2.CopyLink("post-1")).effects,
        )
        assertEquals(
            listOf(SocialEffectV2.ShareItem("岛民甲", "https://social.example/@jia/post-1")),
            SocialReducerV2.reduce(linked, SocialEventV2.ShareItem("post-1")).effects,
        )

        val unlinked = SocialStateV2(
            sources = listOf(mastodon),
            items = listOf(testSocialPostV2(canonicalUrl = null)),
            phase = SocialLoadPhaseV2.Ready,
        )
        val noLink = SocialReducerV2.reduce(unlinked, SocialEventV2.OpenOriginal("post-1"))
        assertTrue(noLink.effects.isEmpty())
        assertEquals("该动态没有可打开的原文链接", noLink.state.notice)

        val noShare = SocialReducerV2.reduce(unlinked, SocialEventV2.ShareItem("post-1"))
        assertTrue(noShare.effects.isEmpty())
        assertEquals("该动态没有可分享的链接", noShare.state.notice)
    }

    @Test
    fun openingARowHandsTheScopeItemToTheHost() {
        val reduction = SocialReducerV2.reduce(loadedState(), SocialEventV2.OpenItem("post-1"))

        val effect = reduction.effects.single() as SocialEffectV2.OpenItem
        assertEquals("post-1", effect.item.id)
    }

    @Test
    fun aSourceScopedEmptyListIsReportedAsFilteredEmpty() {
        val state = SocialStateV2(
            sources = listOf(mastodon, another),
            selectedSourceId = SOCIAL_SOURCE_ID,
            phase = SocialLoadPhaseV2.Ready,
            items = emptyList(),
        )

        assertEquals(ThreadEmptyReasonV2.FilteredEmpty, state.emptyReason())
    }

    @Test
    fun selectSourceClearsStaleFailuresFromThePreviousScope() {
        val state = SocialReducerV2.reduce(
            loadedState(),
            SocialEventV2.Synced(
                failures = listOf(SocialSourceFailureV2("another", "另一个实例", "超时")),
            ),
        ).state

        val switched = SocialReducerV2.reduce(state, SocialEventV2.SelectSource("another")).state
        assertTrue(switched.sourceFailures.isEmpty())
        assertNull(switched.lastSyncLabel)
    }
}
