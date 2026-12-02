package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ProductActionRequest

/** Everything that can happen to the Activity Center screen, including async completions. */
sealed interface ActivityCenterAction {
    data class FilterChanged(val filter: ActivityCenterContract.Filter) : ActivityCenterAction
    data class QueryChanged(val query: String) : ActivityCenterAction
    data class SnapshotLoaded(val snapshot: ActivityCenterSnapshot) : ActivityCenterAction
    data class RunningConflictKeysLoaded(val keys: Set<String>) : ActivityCenterAction
    /** Ask for confirmation before running a dangerous action. */
    data class ConfirmationRequested(val request: ProductActionRequest) : ActivityCenterAction
    data object ConfirmationDismissed : ActivityCenterAction
    /** A confirmed execution starts (or is rejected); the dialog is always closed. */
    data object PendingActionCleared : ActivityCenterAction
    data class ActionCompleted(
        val message: String,
        val outputTitle: String?,
        val outputPayload: String?,
    ) : ActivityCenterAction
    data class MessageSet(val message: String) : ActivityCenterAction
    data class ActionFailed(val message: String) : ActivityCenterAction
    data object OutputDismissed : ActivityCenterAction
    data object MessageShown : ActivityCenterAction
}

/**
 * Pure, synchronous state transitions for the Activity Center.
 *
 * No coroutines, repositories or Compose here: given the same state and action the result is
 * always identical, which is what makes the screen cheap to test.
 */
object ActivityCenterReducer {

    /** Same bound the screen always applied to its search box. */
    const val MAX_QUERY_LENGTH = 160

    fun reduce(
        state: ActivityCenterUiState,
        action: ActivityCenterAction,
    ): ActivityCenterUiState = when (action) {
        is ActivityCenterAction.FilterChanged -> state.copy(filter = action.filter)

        is ActivityCenterAction.QueryChanged -> state.copy(
            query = action.query.take(MAX_QUERY_LENGTH),
        )

        is ActivityCenterAction.SnapshotLoaded -> state.copy(snapshot = action.snapshot)

        is ActivityCenterAction.RunningConflictKeysLoaded ->
            state.copy(runningConflictKeys = action.keys)

        is ActivityCenterAction.ConfirmationRequested ->
            state.copy(pendingDangerAction = action.request)

        ActivityCenterAction.ConfirmationDismissed -> state.copy(pendingDangerAction = null)

        ActivityCenterAction.PendingActionCleared -> state.copy(pendingDangerAction = null)

        is ActivityCenterAction.ActionCompleted -> state.copy(
            message = action.message,
            outputTitle = action.outputTitle,
            outputPayload = action.outputPayload,
        )

        is ActivityCenterAction.MessageSet -> state.copy(message = action.message)

        is ActivityCenterAction.ActionFailed -> state.copy(message = action.message)

        ActivityCenterAction.OutputDismissed -> state.copy(
            outputTitle = null,
            outputPayload = null,
        )

        ActivityCenterAction.MessageShown -> state.copy(message = null)
    }
}
