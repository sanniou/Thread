package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityCenterReducerTest {

    @Test
    fun queryChangeIsTruncatedTo160Characters() {
        val next = ActivityCenterReducer.reduce(
            ActivityCenterUiState(),
            ActivityCenterAction.QueryChanged("x".repeat(200)),
        )

        assertEquals(160, next.query.length)
    }

    @Test
    fun filterChangeIsIndependentFromTheSnapshot() {
        val snapshot = ActivityCenterSnapshot(items = listOf(testActivityItem("a")))
        val state = ActivityCenterUiState(snapshot = snapshot)

        val next = ActivityCenterReducer.reduce(
            state,
            ActivityCenterAction.FilterChanged(ActivityCenterContract.Filter.RUNNING),
        )

        assertEquals(ActivityCenterContract.Filter.RUNNING, next.filter)
        assertEquals(snapshot, next.snapshot)
    }

    @Test
    fun visibleItemsApplyFilterAndSearchProjection() {
        val state = ActivityCenterUiState(
            snapshot = ActivityCenterSnapshot(
                items = listOf(
                    testActivityItem("ready", state = ActivityState.READY, title = "Alpha"),
                    testActivityItem("running", state = ActivityState.RUNNING, title = "Alpha"),
                    testActivityItem("failed", state = ActivityState.FAILED, title = "Beta"),
                ),
            ),
            filter = ActivityCenterContract.Filter.ATTENTION,
        )

        assertEquals(listOf("ready", "failed"), state.visibleItems.map { it.id })

        val filtered = state.copy(query = "alpha")
        assertEquals(listOf("ready"), filtered.visibleItems.map { it.id })
    }

    @Test
    fun confirmationRequestedAndDismissedTransitionThePendingAction() {
        val request = ProductActionRequest(ProductActionType.RESTORE_FROM_WEBDAV)

        val pending = ActivityCenterReducer.reduce(
            ActivityCenterUiState(),
            ActivityCenterAction.ConfirmationRequested(request),
        )
        assertEquals(request, pending.pendingDangerAction)

        assertNull(
            ActivityCenterReducer.reduce(pending, ActivityCenterAction.ConfirmationDismissed)
                .pendingDangerAction,
        )
        assertNull(
            ActivityCenterReducer.reduce(pending, ActivityCenterAction.PendingActionCleared)
                .pendingDangerAction,
        )
    }

    @Test
    fun completedActionsPublishMessageAndOutput() {
        val next = ActivityCenterReducer.reduce(
            ActivityCenterUiState(pendingDangerAction = ProductActionRequest(ProductActionType.EXPORT_DIAGNOSTIC)),
            ActivityCenterAction.ActionCompleted(
                message = "exported",
                outputTitle = "EXPORT DIAGNOSTIC",
                outputPayload = "payload",
            ),
        )

        assertEquals("exported", next.message)
        assertEquals("EXPORT DIAGNOSTIC", next.outputTitle)
        assertEquals("payload", next.outputPayload)
    }

    @Test
    fun messageActionsAndOutputDismissalAreIndependent() {
        val state = ActivityCenterUiState(outputTitle = "title", outputPayload = "payload")

        assertEquals(
            "cleared",
            ActivityCenterReducer.reduce(state, ActivityCenterAction.MessageSet("cleared")).message,
        )
        assertEquals(
            "failed",
            ActivityCenterReducer.reduce(state, ActivityCenterAction.ActionFailed("failed")).message,
        )
        assertEquals(
            null,
            ActivityCenterReducer.reduce(state, ActivityCenterAction.MessageShown).message,
        )

        val dismissed = ActivityCenterReducer.reduce(state, ActivityCenterAction.OutputDismissed)
        assertNull(dismissed.outputTitle)
        assertNull(dismissed.outputPayload)
    }

    @Test
    fun runningKeysAndSnapshotAreStoredVerbatim() {
        val snapshot = ActivityCenterSnapshot()
        val keys = setOf("source:a", "diagnostic-export")

        val next = ActivityCenterReducer.reduce(
            ActivityCenterReducer.reduce(
                ActivityCenterUiState(),
                ActivityCenterAction.SnapshotLoaded(snapshot),
            ),
            ActivityCenterAction.RunningConflictKeysLoaded(keys),
        )

        assertEquals(snapshot, next.snapshot)
        assertTrue(next.runningConflictKeys.containsAll(keys))
    }
}
