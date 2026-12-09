package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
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
class ThreadReducerTrackingTest {

    private fun state(
        capabilities: SourceCapabilities = PreviewDiscourseCapabilities,
        watchLevel: ThreadWatchLevel? = null,
        sheetOpen: Boolean = false,
        pending: ThreadWatchLevel? = null,
    ): ThreadState = ThreadState(
        header = previewHeader(capabilities).copy(watchLevel = watchLevel),
        dialect = threadDialect(capabilities),
        phase = ThreadPhase.Ready,
        watchSheetOpen = sheetOpen,
        watchPending = pending,
    )

    @Test
    fun theDialectOnlyAdvertisesTrackingWhenTheSourceDeclaresIt() {
        assertTrue(threadDialect(PreviewDiscourseCapabilities).supportsTracking)
        assertEquals(
            false,
            threadDialect(PreviewTiebaCapabilities).supportsTracking,
        )
    }

    @Test
    fun openingTheSheetWithoutTheCapabilityChangesNothing() {
        val tieba = state(capabilities = PreviewTiebaCapabilities)

        val reduction = ThreadReducer.reduce(tieba, ThreadEvent.OpenWatchSheet)

        assertEquals(tieba, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun openingTheSheetWithTheCapabilityOnlyOpensIt() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.OpenWatchSheet)

        assertTrue(reduction.state.watchSheetOpen)
        assertNull(reduction.state.watchPending)
        assertTrue(reduction.effects.isEmpty(), "opening the sheet sends nothing")
    }

    @Test
    fun choosingTheCurrentLevelJustClosesTheSheet() {
        val current = state(watchLevel = ThreadWatchLevel.Watching, sheetOpen = true)

        val reduction = ThreadReducer.reduce(
            current,
            ThreadEvent.SetWatchLevel(ThreadWatchLevel.Watching),
        )

        assertEquals(false, reduction.state.watchSheetOpen)
        assertTrue(reduction.effects.isEmpty(), "no request for a level already stored")
    }

    @Test
    fun choosingANewLevelEmitsTheWriteAndMarksItPending() {
        val reduction = ThreadReducer.reduce(
            state(watchLevel = ThreadWatchLevel.Regular, sheetOpen = true),
            ThreadEvent.SetWatchLevel(ThreadWatchLevel.Muted),
        )

        assertEquals(ThreadWatchLevel.Muted, reduction.state.watchPending)
        assertTrue(reduction.state.watchSheetOpen, "the sheet waits for the server")
        assertEquals(
            listOf(
                ThreadEffect.SetWatchLevel(
                    sourceId = reduction.state.header!!.sourceId,
                    topicId = reduction.state.header!!.topicId,
                    level = ThreadWatchLevel.Muted,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun aSecondTapWhileTheWriteIsInFlightIsIgnored() {
        val busy = state(
            watchLevel = ThreadWatchLevel.Regular,
            sheetOpen = true,
            pending = ThreadWatchLevel.Muted,
        )

        val reduction = ThreadReducer.reduce(
            busy,
            ThreadEvent.SetWatchLevel(ThreadWatchLevel.Watching),
        )

        assertEquals(busy, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun theServerAcceptingTheLevelStoresItAndClosesTheSheet() {
        val pending = state(
            watchLevel = ThreadWatchLevel.Regular,
            sheetOpen = true,
            pending = ThreadWatchLevel.Tracking,
        )

        val reduction = ThreadReducer.reduce(
            pending,
            ThreadEvent.WatchLevelSettled(ThreadWatchLevel.Tracking),
        )

        assertEquals(ThreadWatchLevel.Tracking, reduction.state.header?.watchLevel)
        assertEquals(false, reduction.state.watchSheetOpen)
        assertNull(reduction.state.watchPending)
    }

    @Test
    fun aServerRefusalKeepsTheSheetOpenAndTheLevelUnchanged() {
        val pending = state(
            watchLevel = ThreadWatchLevel.Regular,
            sheetOpen = true,
            pending = ThreadWatchLevel.Watching,
        )

        val reduction = ThreadReducer.reduce(
            pending,
            ThreadEvent.WatchLevelFailed("服务器拒绝了这次修改"),
        )

        assertEquals(ThreadWatchLevel.Regular, reduction.state.header?.watchLevel)
        assertTrue(reduction.state.watchSheetOpen)
        assertNull(reduction.state.watchPending)
        assertEquals(
            listOf(ThreadEffect.Notify("服务器拒绝了这次修改")),
            reduction.effects,
        )
    }

    @Test
    fun markUnreadEmitsTheServerCallForASourceThatTracks() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.MarkTopicUnread)

        assertEquals(
            listOf(
                ThreadEffect.MarkTopicUnread(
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

        val reduction = ThreadReducer.reduce(tieba, ThreadEvent.MarkTopicUnread)

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aFailedMarkUnreadSaysSoInsteadOfClaimingSuccess() {
        val reduction = ThreadReducer.reduce(
            state(),
            ThreadEvent.MarkTopicUnreadFailed("网络不可用"),
        )

        assertEquals(listOf(ThreadEffect.Notify("网络不可用")), reduction.effects)
    }
}
