package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.paging.PageToken
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The timeline row and the reading pane are two independent stores on two
 * independent routes. The repository is the single source of truth, but nothing
 * told the *other* store that the server already answered — so a like performed
 * in the reading pane left the timeline row showing the old count until a full
 * refresh. These tests pin the missing link.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SocialInteractionBusV2Test {

    @Test
    fun anInteractionInTheReadingPaneUpdatesTheTimelineRow() = runTest {
        val bus = SocialInteractionBusV2()
        val before = testSocialPostV2()
        val after = before.counting(SocialInteraction.LIKE, 4L)
        val timeline = loadedTimeline(bus, before, this)
        val detail = SocialDetailStoreV2(
            dependencies = FakeSocialDependencies(
                onInteract = { _, _, _ -> Result.success(after) },
            ),
            scope = storeScope(),
            initialState = SocialDetailStateV2(
                sourceId = SOCIAL_SOURCE_ID,
                postId = before.id,
                post = before,
            ),
            interactionBus = bus,
        )

        timeline.start()
        // Let the bus subscription actually start before anything is published:
        // a store subscribes when its screen mounts, which is always earlier than
        // the first interaction a person can make.
        advanceUntilIdle()
        detail.dispatch(SocialDetailEventV2.ToggleInteraction(SocialInteraction.LIKE))
        advanceUntilIdle()

        assertEquals(
            4L,
            timeline.state.value.item(before.id)?.post?.interactionCounts
                ?.get(SocialInteraction.LIKE),
            "the timeline row must adopt the post the reading pane just confirmed",
        )
    }

    @Test
    fun aFailedInteractionPublishesNothing() = runTest {
        val bus = SocialInteractionBusV2()
        val before = testSocialPostV2()
        val timeline = loadedTimeline(bus, before, this)
        val detail = SocialDetailStoreV2(
            dependencies = FakeSocialDependencies(
                onInteract = { _, _, _ -> Result.failure(IllegalStateException("403")) },
            ),
            scope = storeScope(),
            initialState = SocialDetailStateV2(
                sourceId = SOCIAL_SOURCE_ID,
                postId = before.id,
                post = before,
            ),
            interactionBus = bus,
        )

        timeline.start()
        // Let the bus subscription actually start before anything is published:
        // a store subscribes when its screen mounts, which is always earlier than
        // the first interaction a person can make.
        advanceUntilIdle()
        detail.dispatch(SocialDetailEventV2.ToggleInteraction(SocialInteraction.LIKE))
        advanceUntilIdle()

        assertEquals(
            before,
            timeline.state.value.item(before.id),
            "a rejected interaction must never leak into another surface",
        )
    }

    @Test
    fun aTimelineInteractionReachesTheReadingPane() = runTest {
        val bus = SocialInteractionBusV2()
        val before = testSocialPostV2()
        val after = before.counting(SocialInteraction.REPOST, 2L)
        val timeline = SocialStoreV2(
            dependencies = FakeSocialDependencies(
                onInteract = { _, _, _ -> Result.success(after) },
                onLoad = {
                    Result.success(SocialPageDataV2(items = listOf(before), hasMore = true))
                },
            ),
            scope = storeScope(),
            initialState = timelineState(before),
            interactionBus = bus,
        )
        val detail = SocialDetailStoreV2(
            dependencies = FakeSocialDependencies(
                onDetail = { _, _ -> Result.success(SocialDetailDataV2(post = before)) },
            ),
            scope = storeScope(),
            initialState = SocialDetailStateV2(
                sourceId = SOCIAL_SOURCE_ID,
                postId = before.id,
                post = before,
            ),
            interactionBus = bus,
        )

        detail.start()
        advanceUntilIdle()
        timeline.dispatch(
            SocialEventV2.ToggleInteraction(before.id, SocialInteraction.REPOST),
        )
        advanceUntilIdle()

        assertEquals(after, detail.state.value.post)
    }

    @Test
    fun anUnrelatedPostOnTheBusIsIgnored() = runTest {
        val bus = SocialInteractionBusV2()
        val before = testSocialPostV2()
        val timeline = loadedTimeline(bus, before, this)
        timeline.start()
        advanceUntilIdle()

        bus.publish(testSocialPostV2(id = "post-other"))
        advanceUntilIdle()

        assertEquals(
            listOf(before),
            timeline.state.value.items,
            "the bus carries a post, not a global refresh",
        )
    }

    @Test
    fun detachedStoresDoNotSeeEachOther() = runTest {
        val before = testSocialPostV2()
        val after = before.counting(SocialInteraction.LIKE, 9L)
        val timeline = SocialStoreV2(
            dependencies = FakeSocialDependencies(
                onLoad = {
                    Result.success(SocialPageDataV2(items = listOf(before), hasMore = true))
                },
            ),
            scope = storeScope(),
            initialState = timelineState(before),
        )
        val detail = SocialDetailStoreV2(
            dependencies = FakeSocialDependencies(
                onInteract = { _, _, _ -> Result.success(after) },
            ),
            scope = storeScope(),
            initialState = SocialDetailStateV2(
                sourceId = SOCIAL_SOURCE_ID,
                postId = before.id,
                post = before,
            ),
        )

        timeline.start()
        // Let the bus subscription actually start before anything is published:
        // a store subscribes when its screen mounts, which is always earlier than
        // the first interaction a person can make.
        advanceUntilIdle()
        detail.dispatch(SocialDetailEventV2.ToggleInteraction(SocialInteraction.LIKE))
        advanceUntilIdle()

        assertEquals(
            before,
            timeline.state.value.item(before.id),
            "previews and isolated screens must not share global state",
        )
    }

    @Test
    fun stoppingTheStoreDetachesItFromTheBus() = runTest {
        val bus = SocialInteractionBusV2()
        val before = testSocialPostV2()
        val timeline = loadedTimeline(bus, before, this)
        timeline.start()
        advanceUntilIdle()
        timeline.stop()
        advanceUntilIdle()

        bus.publish(before.counting(SocialInteraction.LIKE, 50L))
        advanceUntilIdle()

        assertEquals(
            before,
            timeline.state.value.item(before.id),
            "a stopped store must not keep a live collector on the shared bus",
        )
    }

    /**
     * A store's scope for a test: unconfined so the bus subscription is live the
     * moment it is launched (a real screen subscribes before any interaction can
     * happen), and a child of `backgroundScope` so it is cancelled when the test
     * ends instead of keeping `runTest` waiting.
     */
    private fun TestScope.storeScope(): CoroutineScope =
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))

    private fun SocialPostV2.counting(
        interaction: SocialInteraction,
        count: Long,
    ): SocialPostV2 = copy(
        post = post.copy(
            interactionCounts = post.interactionCounts + (interaction to count),
        ),
    )

    private fun timelineState(post: SocialPostV2) = SocialStateV2(
        sources = listOf(SocialSourceV2(SOCIAL_SOURCE_ID, "Mastodon 实例")),
        items = listOf(post),
        phase = SocialLoadPhaseV2.Ready,
        nextToken = PageToken("initial"),
        hasMore = true,
    )

    /**
     * A store that is already mounted on [post]: the loaded state is in place
     * before `start()`, so `start()` only subscribes instead of re-reading the
     * first page and wiping the row the bus is about to update.
     */
    private fun loadedTimeline(
        bus: SocialInteractionBusV2,
        post: SocialPostV2,
        scope: TestScope,
    ) = SocialStoreV2(
        dependencies = FakeSocialDependencies(
            onLoad = {
                Result.success(SocialPageDataV2(items = listOf(post), hasMore = true))
            },
        ),
        scope = scope.storeScope(),
        initialState = timelineState(post),
        interactionBus = bus,
    )
}
