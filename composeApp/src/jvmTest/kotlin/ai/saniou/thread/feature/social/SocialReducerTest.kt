package ai.saniou.thread.feature.social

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
class SocialReducerTest {

    private val mastodon = SocialSource(SOCIAL_SOURCE_ID, "Mastodon 实例")
    private val another = SocialSource("another", "另一个实例")

    private fun loadedState(
        items: List<SocialPostV2> = listOf(testSocialPost()),
        nextToken: PageToken? = PageToken("next-token"),
    ): SocialState = SocialReducer.reduce(
        SocialState().copy(
            sources = listOf(mastodon, another),
            phase = SocialLoadPhase.Loading,
        ),
        SocialEvent.Loaded(items = items, nextToken = nextToken),
    ).state

    @Test
    fun sourcesLoadedWithNoRowsAsksForTheFirstCachePage() {
        val reduction = SocialReducer.reduce(
            SocialState(),
            SocialEvent.SourcesLoaded(listOf(mastodon, another)),
        )

        assertEquals(listOf(mastodon, another), reduction.state.sources)
        assertEquals(
            listOf(SocialEffect.Load(SocialQuery(), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun sourcesWithoutAnySocialSourceAreAnHonestEmptyState() {
        val reduction = SocialReducer.reduce(
            SocialState(),
            SocialEvent.SourcesLoaded(emptyList()),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(SocialLoadPhase.Ready, reduction.state.phase)
        assertFalse(reduction.state.hasMore)
        assertEquals(ThreadEmptyReasonV2.NoContent, reduction.state.emptyReason())
    }

    @Test
    fun loadedPageDrivesRowsTokenAndMoreFlag() {
        val rows = listOf(testSocialPost(id = "a"), testSocialPost(id = "b"))
        val token = PageToken("page-2")
        val state = SocialReducer.reduce(
            SocialState(sources = listOf(mastodon)),
            SocialEvent.Loaded(items = rows, nextToken = token, totalItems = 7),
        ).state

        assertEquals(rows, state.items)
        assertEquals(token, state.nextToken)
        assertTrue(state.hasMore)
        assertEquals(7L, state.totalItems)
        assertEquals(SocialLoadPhase.Ready, state.phase)
        assertNull(state.emptyReason())
    }

    @Test
    fun aPageWithoutATokenEndsTheWalkEvenWhenItWasFull() {
        val rows = listOf(testSocialPost(id = "a"), testSocialPost(id = "b"))
        val state = SocialReducer.reduce(
            SocialState(sources = listOf(mastodon)),
            SocialEvent.Loaded(items = rows, nextToken = null),
        ).state

        assertNull(state.nextToken)
        assertFalse(state.hasMore, "hasMore comes from the token, never from a full page")
    }

    @Test
    fun loadMoreAsksForThePageAfterTheReturnedToken() {
        val token = PageToken("after-last-row")
        val state = loadedState(nextToken = token)
        val reduction = SocialReducer.reduce(state, SocialEvent.LoadMore)

        assertEquals(SocialLoadPhase.LoadingMore, reduction.state.phase)
        assertEquals(
            listOf(
                SocialEffect.Sync(
                    query = SocialQuery(anchor = PageAnchor.After(token)),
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
            SocialReducer.reduce(
                loadedState(nextToken = null),
                SocialEvent.LoadMore,
            ).effects.isEmpty(),
        )
        assertTrue(
            SocialReducer.reduce(
                loadedState().copy(phase = SocialLoadPhase.Refreshing),
                SocialEvent.LoadMore,
            ).effects.isEmpty(),
        )
    }

    @Test
    fun appendedPageMergesByIdWithoutDuplicatingTheAlreadyLoadedRow() {
        val first = testSocialPost(id = "a")
        val second = testSocialPost(id = "b")
        val state = loadedState(items = listOf(first))

        val appended = SocialReducer.reduce(
            state,
            SocialEvent.Loaded(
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
        val failed = SocialReducer.reduce(
            loadedState(nextToken = token),
            SocialEvent.LoadFailed("网络不可用", append = true),
        ).state

        assertEquals(token, failed.nextToken)
        assertTrue(failed.hasMore, "a failed append keeps the token for a retry")
        assertEquals("网络不可用", failed.loadMoreError)
        assertEquals(1, failed.items.size)

        val retry = SocialReducer.reduce(failed, SocialEvent.LoadMore)
        assertEquals(
            listOf(
                SocialEffect.Sync(
                    query = SocialQuery(anchor = PageAnchor.After(token)),
                    older = true,
                    append = true,
                ),
            ),
            retry.effects,
        )
    }

    @Test
    fun aStaleAppendTokenRestartsTheFirstPageOnce() {
        val stale = SocialReducer.reduce(
            loadedState(nextToken = PageToken("stale")),
            SocialEvent.LoadFailed("token is stale", append = true, staleToken = true),
        )

        assertNull(stale.state.nextToken)
        assertFalse(stale.state.hasMore)
        assertEquals(SocialLoadPhase.Refreshing, stale.state.phase)
        assertEquals(
            listOf(SocialEffect.Load(SocialQuery(), append = false)),
            stale.effects,
        )

        // A stale answer to that restart is a normal first-page failure, not
        // another restart: the reducer cannot loop.
        val again = SocialReducer.reduce(
            stale.state,
            SocialEvent.LoadFailed("token is stale", append = false, staleToken = true),
        )
        assertTrue(again.effects.isEmpty())
        assertEquals(SocialLoadPhase.Ready, again.state.phase)
        assertEquals("token is stale", again.state.bannerMessage)
    }

    @Test
    fun selectingASourceResetsTheWindowAndReadsThatScope() {
        val reduction = SocialReducer.reduce(
            loadedState(),
            SocialEvent.SelectSource(SOCIAL_SOURCE_ID),
        )

        assertTrue(reduction.state.items.isEmpty())
        assertEquals(SOCIAL_SOURCE_ID, reduction.state.selectedSourceId)
        assertEquals(SocialLoadPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(SocialEffect.Load(SocialQuery(sourceId = SOCIAL_SOURCE_ID), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun selectingTheSameSourceIsANoOp() {
        val state = loadedState().copy(selectedSourceId = SOCIAL_SOURCE_ID)
        assertTrue(SocialReducer.reduce(state, SocialEvent.SelectSource(SOCIAL_SOURCE_ID)).effects.isEmpty())
    }

    @Test
    fun reloadingSourcesAfterAManagementChangeReReadsTheVisibleScope() {
        val state = loadedState().copy(selectedSourceId = SOCIAL_SOURCE_ID)

        val reduction = SocialReducer.reduce(
            state,
            SocialEvent.SourcesLoaded(listOf(mastodon, another), reloadTimeline = true),
        )

        assertTrue(reduction.state.items.isEmpty())
        assertEquals(SocialLoadPhase.Loading, reduction.state.phase)
        assertEquals(SOCIAL_SOURCE_ID, reduction.state.selectedSourceId)
        assertEquals(
            listOf(SocialEffect.Load(SocialQuery(sourceId = SOCIAL_SOURCE_ID), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun aRemovedOrDisabledSelectedSourceFallsBackToAllSourcesAndReloads() {
        val state = loadedState().copy(selectedSourceId = SOCIAL_SOURCE_ID)

        val reduction = SocialReducer.reduce(
            state,
            SocialEvent.SourcesLoaded(listOf(another)),
        )

        assertNull(reduction.state.selectedSourceId)
        assertTrue(reduction.state.items.isEmpty())
        assertEquals(
            listOf(SocialEffect.Load(SocialQuery(sourceId = null), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun reloadSourcesKeepsTheWindowUntilTheEnabledListArrives() {
        val state = loadedState()

        val reduction = SocialReducer.reduce(state, SocialEvent.ReloadSources)

        assertEquals(state.items, reduction.state.items)
        assertEquals(
            listOf(SocialEffect.LoadSources(reloadTimeline = true)),
            reduction.effects,
        )
    }

    @Test
    fun refreshKeepsRowsOnScreenWhileTheConnectorRuns() {
        val reduction = SocialReducer.reduce(loadedState(), SocialEvent.Refresh)

        assertEquals(SocialLoadPhase.Refreshing, reduction.state.phase)
        assertEquals(1, reduction.state.items.size)
        assertEquals(
            listOf(SocialEffect.Sync(SocialQuery(), older = false, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun aSyncFailureOverLoadedRowsBecomesABannerAndKeepsTheRows() {
        val state = SocialReducer.reduce(
            loadedState(),
            SocialEvent.SyncFailed("网络不可用", offline = true),
        ).state

        assertEquals("网络不可用", state.bannerMessage)
        assertNull(state.errorMessage)
        assertEquals(1, state.items.size)
        assertTrue(state.offline)
        assertEquals(SocialLoadPhase.Ready, state.phase)
    }

    @Test
    fun aSyncFailureWithNothingLoadedBecomesTheErrorPane() {
        val state = SocialReducer.reduce(
            SocialState(sources = listOf(mastodon)),
            SocialEvent.SyncFailed("网络不可用", offline = true),
        ).state

        assertEquals("网络不可用", state.errorMessage)
        assertTrue(state.items.isEmpty())
        assertEquals(ThreadEmptyReasonV2.Error, state.emptyReason())
    }

    @Test
    fun perSourceFailuresAreReportedWithTheirNamesAndKeepTheOtherSourcesRows() {
        val state = SocialReducer.reduce(
            loadedState(),
            SocialEvent.Synced(
                refreshedSourceIds = setOf(SOCIAL_SOURCE_ID),
                failures = listOf(
                    SocialSourceFailure("another", "另一个实例", "token 已过期"),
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
        val state = SocialReducer.reduce(
            loadedState(),
            SocialEvent.Synced(
                failures = listOf(SocialSourceFailure("another", "另一个实例", "超时")),
            ),
        ).state

        assertTrue(state.offline)
    }

    @Test
    fun dismissingTheBannerHidesFailuresButKeepsRows() {
        val state = SocialReducer.reduce(
            loadedState(),
            SocialEvent.Synced(
                failures = listOf(SocialSourceFailure("another", "另一个实例", "超时")),
            ),
        ).state
        val dismissed = SocialReducer.reduce(state, SocialEvent.DismissBanner).state

        assertFalse(dismissed.showsSourceFailures)
        assertEquals(1, dismissed.items.size)
    }

    @Test
    fun aPermittedInteractionTogglesOptimisticallyAndPersistsOnce() {
        val reduction = SocialReducer.reduce(
            loadedState(),
            SocialEvent.ToggleInteraction("post-1", SocialInteraction.LIKE),
        )

        val item = reduction.state.items.single()
        assertTrue(item.active(SocialInteraction.LIKE))
        assertEquals(4, item.count(SocialInteraction.LIKE))
        assertTrue(reduction.state.isPending("post-1", SocialInteraction.LIKE))
        assertEquals(1, reduction.effects.size)
        val effect = reduction.effects.single() as SocialEffect.PersistInteraction
        assertEquals("post-1", effect.item.id)
        assertEquals(SocialInteraction.LIKE, effect.interaction)
        assertTrue(effect.enabled)
    }

    @Test
    fun aSecondInteractionOnAPostWithOneInFlightIsIgnored() {
        val pending = SocialReducer.reduce(
            loadedState(),
            SocialEvent.ToggleInteraction("post-1", SocialInteraction.LIKE),
        ).state

        val second = SocialReducer.reduce(
            pending,
            SocialEvent.ToggleInteraction("post-1", SocialInteraction.REPOST),
        )
        assertTrue(second.effects.isEmpty())
        assertEquals(pending, second.state)
    }

    @Test
    fun interactionsThePostDoesNotPermitAreNeverSent() {
        val state = loadedState(
            items = listOf(
                testSocialPost(
                    permitted = setOf(SocialInteraction.LIKE),
                    counts = mapOf(SocialInteraction.LIKE to 1),
                ),
            ),
        )

        val reduction = SocialReducer.reduce(
            state,
            SocialEvent.ToggleInteraction("post-1", SocialInteraction.REPOST),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(state, reduction.state)
    }

    @Test
    fun onlyInteractionsTheRepositoryCanExecuteBecomeButtons() {
        val item = testSocialPost(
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
        val pending = SocialReducer.reduce(
            loadedState(),
            SocialEvent.ToggleInteraction("post-1", SocialInteraction.LIKE),
        ).state

        val failed = SocialReducer.reduce(
            pending,
            SocialEvent.InteractionFailed("post-1", SocialInteraction.LIKE, "服务器拒绝了这次操作"),
        ).state

        val item = failed.items.single()
        assertFalse(item.active(SocialInteraction.LIKE))
        assertEquals(3, item.count(SocialInteraction.LIKE))
        assertFalse(failed.isPending("post-1", SocialInteraction.LIKE))
        assertEquals("服务器拒绝了这次操作", failed.notice)
    }

    @Test
    fun aSucceededInteractionUsesTheServerCounts() {
        val pending = SocialReducer.reduce(
            loadedState(),
            SocialEvent.ToggleInteraction("post-1", SocialInteraction.LIKE),
        ).state
        val server = testSocialPost(
            counts = mapOf(
                SocialInteraction.LIKE to 9,
                SocialInteraction.REPOST to 1,
            ),
            active = setOf(SocialInteraction.LIKE),
        )

        val succeeded = SocialReducer.reduce(
            pending,
            SocialEvent.InteractionSucceeded(server),
        ).state

        assertEquals(9, succeeded.items.single().count(SocialInteraction.LIKE))
        assertFalse(succeeded.isPending("post-1", SocialInteraction.LIKE))
    }

    @Test
    fun openOriginalCopiesAndSharesOnlyExistWhenThePostHasALink() {
        val linked = loadedState()
        assertEquals(
            listOf(SocialEffect.OpenExternal("https://social.example/@jia/post-1")),
            SocialReducer.reduce(linked, SocialEvent.OpenOriginal("post-1")).effects,
        )
        assertEquals(
            listOf(SocialEffect.CopyToClipboard("https://social.example/@jia/post-1")),
            SocialReducer.reduce(linked, SocialEvent.CopyLink("post-1")).effects,
        )
        assertEquals(
            listOf(SocialEffect.ShareItem("岛民甲", "https://social.example/@jia/post-1")),
            SocialReducer.reduce(linked, SocialEvent.ShareItem("post-1")).effects,
        )

        val unlinked = SocialState(
            sources = listOf(mastodon),
            items = listOf(testSocialPost(canonicalUrl = null)),
            phase = SocialLoadPhase.Ready,
        )
        val noLink = SocialReducer.reduce(unlinked, SocialEvent.OpenOriginal("post-1"))
        assertTrue(noLink.effects.isEmpty())
        assertEquals("该动态没有可打开的原文链接", noLink.state.notice)

        val noShare = SocialReducer.reduce(unlinked, SocialEvent.ShareItem("post-1"))
        assertTrue(noShare.effects.isEmpty())
        assertEquals("该动态没有可分享的链接", noShare.state.notice)
    }

    @Test
    fun openingARowHandsTheScopeItemToTheHost() {
        val reduction = SocialReducer.reduce(loadedState(), SocialEvent.OpenItem("post-1"))

        val effect = reduction.effects.single() as SocialEffect.OpenItem
        assertEquals("post-1", effect.item.id)
    }

    @Test
    fun aSourceScopedEmptyListIsReportedAsFilteredEmpty() {
        val state = SocialState(
            sources = listOf(mastodon, another),
            selectedSourceId = SOCIAL_SOURCE_ID,
            phase = SocialLoadPhase.Ready,
            items = emptyList(),
        )

        assertEquals(ThreadEmptyReasonV2.FilteredEmpty, state.emptyReason())
    }

    @Test
    fun selectSourceClearsStaleFailuresFromThePreviousScope() {
        val state = SocialReducer.reduce(
            loadedState(),
            SocialEvent.Synced(
                failures = listOf(SocialSourceFailure("another", "另一个实例", "超时")),
            ),
        ).state

        val switched = SocialReducer.reduce(state, SocialEvent.SelectSource("another")).state
        assertTrue(switched.sourceFailures.isEmpty())
        assertNull(switched.lastSyncLabel)
    }
}
