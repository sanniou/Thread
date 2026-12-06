package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 关注级别与标记未读。
 *
 * The two actions share one capability (`supportsTopicTracking`), so every case asserts both
 * the affordance gate and the effect: a source that cannot track must produce *no* effect,
 * not a failing one that the reader has to interpret.
 */
class ThreadReducerTrackingV2Test {

    private fun state(
        capabilities: SourceCapabilities = PreviewDiscourseCapabilities,
        watchLevel: ThreadWatchLevelV2? = null,
        sheetOpen: Boolean = false,
        pending: ThreadWatchLevelV2? = null,
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(capabilities).copy(watchLevel = watchLevel),
        dialect = threadDialectV2(capabilities),
        phase = ThreadPhaseV2.Ready,
        watchSheetOpen = sheetOpen,
        watchPending = pending,
    )

    @Test
    fun theDialectOnlyAdvertisesTrackingWhenTheSourceDeclaresIt() {
        assertTrue(threadDialectV2(PreviewDiscourseCapabilities).supportsTracking)
        assertEquals(
            false,
            threadDialectV2(PreviewTiebaCapabilities).supportsTracking,
        )
    }

    @Test
    fun openingTheSheetWithoutTheCapabilityChangesNothing() {
        val tieba = state(capabilities = PreviewTiebaCapabilities)

        val reduction = ThreadReducerV2.reduce(tieba, ThreadEventV2.OpenWatchSheet)

        assertEquals(tieba, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun openingTheSheetWithTheCapabilityOnlyOpensIt() {
        val reduction = ThreadReducerV2.reduce(state(), ThreadEventV2.OpenWatchSheet)

        assertTrue(reduction.state.watchSheetOpen)
        assertNull(reduction.state.watchPending)
        assertTrue(reduction.effects.isEmpty(), "opening the sheet sends nothing")
    }

    @Test
    fun choosingTheCurrentLevelJustClosesTheSheet() {
        val current = state(watchLevel = ThreadWatchLevelV2.Watching, sheetOpen = true)

        val reduction = ThreadReducerV2.reduce(
            current,
            ThreadEventV2.SetWatchLevel(ThreadWatchLevelV2.Watching),
        )

        assertEquals(false, reduction.state.watchSheetOpen)
        assertTrue(reduction.effects.isEmpty(), "no request for a level already stored")
    }

    @Test
    fun choosingANewLevelEmitsTheWriteAndMarksItPending() {
        val reduction = ThreadReducerV2.reduce(
            state(watchLevel = ThreadWatchLevelV2.Regular, sheetOpen = true),
            ThreadEventV2.SetWatchLevel(ThreadWatchLevelV2.Muted),
        )

        assertEquals(ThreadWatchLevelV2.Muted, reduction.state.watchPending)
        assertTrue(reduction.state.watchSheetOpen, "the sheet waits for the server")
        assertEquals(
            listOf(
                ThreadEffectV2.SetWatchLevel(
                    sourceId = reduction.state.header!!.sourceId,
                    topicId = reduction.state.header!!.topicId,
                    level = ThreadWatchLevelV2.Muted,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun aSecondTapWhileTheWriteIsInFlightIsIgnored() {
        val busy = state(
            watchLevel = ThreadWatchLevelV2.Regular,
            sheetOpen = true,
            pending = ThreadWatchLevelV2.Muted,
        )

        val reduction = ThreadReducerV2.reduce(
            busy,
            ThreadEventV2.SetWatchLevel(ThreadWatchLevelV2.Watching),
        )

        assertEquals(busy, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun theServerAcceptingTheLevelStoresItAndClosesTheSheet() {
        val pending = state(
            watchLevel = ThreadWatchLevelV2.Regular,
            sheetOpen = true,
            pending = ThreadWatchLevelV2.Tracking,
        )

        val reduction = ThreadReducerV2.reduce(
            pending,
            ThreadEventV2.WatchLevelSettled(ThreadWatchLevelV2.Tracking),
        )

        assertEquals(ThreadWatchLevelV2.Tracking, reduction.state.header?.watchLevel)
        assertEquals(false, reduction.state.watchSheetOpen)
        assertNull(reduction.state.watchPending)
    }

    @Test
    fun aServerRefusalKeepsTheSheetOpenAndTheLevelUnchanged() {
        val pending = state(
            watchLevel = ThreadWatchLevelV2.Regular,
            sheetOpen = true,
            pending = ThreadWatchLevelV2.Watching,
        )

        val reduction = ThreadReducerV2.reduce(
            pending,
            ThreadEventV2.WatchLevelFailed("服务器拒绝了这次修改"),
        )

        assertEquals(ThreadWatchLevelV2.Regular, reduction.state.header?.watchLevel)
        assertTrue(reduction.state.watchSheetOpen)
        assertNull(reduction.state.watchPending)
        assertEquals(
            listOf(ThreadEffectV2.Notify("服务器拒绝了这次修改")),
            reduction.effects,
        )
    }

    @Test
    fun markUnreadEmitsTheServerCallForASourceThatTracks() {
        val reduction = ThreadReducerV2.reduce(state(), ThreadEventV2.MarkTopicUnread)

        assertEquals(
            listOf(
                ThreadEffectV2.MarkTopicUnread(
                    sourceId = reduction.state.header!!.sourceId,
                    topicId = reduction.state.header!!.topicId,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun markUnreadIsRefusedForASourceWithoutTracking() {
        val tieba = state(capabilities = PreviewTiebaCapabilities)

        val reduction = ThreadReducerV2.reduce(tieba, ThreadEventV2.MarkTopicUnread)

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aFailedMarkUnreadSaysSoInsteadOfClaimingSuccess() {
        val reduction = ThreadReducerV2.reduce(
            state(),
            ThreadEventV2.MarkTopicUnreadFailed("网络不可用"),
        )

        assertEquals(listOf(ThreadEffectV2.Notify("网络不可用")), reduction.effects)
    }
}
