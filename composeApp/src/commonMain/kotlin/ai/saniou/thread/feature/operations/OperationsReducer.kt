package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.model.operations.OperationsSnapshot

/** Everything that can happen to the Operations screen, including async completions. */
sealed interface OperationsAction {
    data class FilterChanged(val filter: OperationsContract.Filter) : OperationsAction
    data class SnapshotLoaded(val snapshot: OperationsSnapshot) : OperationsAction
    data class RunningConflictKeysLoaded(val keys: Set<String>) : OperationsAction
    data object ExportStarted : OperationsAction
    data class ExportSucceeded(val message: String, val payload: String?) : OperationsAction
    data class ExportFailed(val message: String) : OperationsAction
    data object ExportFinished : OperationsAction
    data class MessageSet(val message: String) : OperationsAction
    data object DiagnosticDismissed : OperationsAction
    data object MessageShown : OperationsAction
}

/**
 * Pure, synchronous state transitions for the Operations screen.
 *
 * No coroutines, repositories or Compose here: given the same state and action the result is
 * always identical, which is what makes the screen cheap to test.
 */
object OperationsReducer {

    fun reduce(state: OperationsUiState, action: OperationsAction): OperationsUiState =
        when (action) {
            is OperationsAction.FilterChanged -> state.copy(filter = action.filter)

            is OperationsAction.SnapshotLoaded -> state.copy(snapshot = action.snapshot)

            is OperationsAction.RunningConflictKeysLoaded -> state.copy(
                workingSourceIds = state.snapshot.sources
                    .filter { "source:${it.id}" in action.keys }
                    .mapTo(mutableSetOf()) { it.id },
            )

            OperationsAction.ExportStarted -> state.copy(isExportingDiagnostic = true)

            is OperationsAction.ExportSucceeded -> state.copy(
                diagnosticPayload = action.payload,
                message = action.message,
            )

            is OperationsAction.ExportFailed -> state.copy(message = action.message)

            OperationsAction.ExportFinished -> state.copy(isExportingDiagnostic = false)

            is OperationsAction.MessageSet -> state.copy(message = action.message)

            OperationsAction.DiagnosticDismissed -> state.copy(diagnosticPayload = null)

            OperationsAction.MessageShown -> state.copy(message = null)
        }
}
