package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OperationsReducerTest {

    @Test
    fun filterChangeOnlyTouchesTheFilter() {
        val snapshot = OperationsSnapshot(sources = listOf(testSource("a")))

        val next = OperationsReducer.reduce(
            OperationsUiState(snapshot = snapshot),
            OperationsAction.FilterChanged(OperationsContract.Filter.ATTENTION),
        )

        assertEquals(OperationsContract.Filter.ATTENTION, next.filter)
        assertEquals(snapshot, next.snapshot)
    }

    @Test
    fun visibleSourcesApplyTheFilter() {
        val state = OperationsUiState(
            snapshot = OperationsSnapshot(
                sources = listOf(
                    testSource("forum", kind = ContentSourceKind.FORUM),
                    testSource("reader", kind = ContentSourceKind.READER),
                    testSource("offline", kind = ContentSourceKind.READER, state = SourceOperationalState.OFFLINE),
                ),
            ),
            filter = OperationsContract.Filter.ATTENTION,
        )

        assertEquals(listOf("offline"), state.visibleSources.map { it.id })
        assertEquals(
            listOf("forum"),
            state.copy(filter = OperationsContract.Filter.FORUM).visibleSources.map { it.id },
        )
    }

    @Test
    fun conflictKeysDeriveWorkingSourceIdsFromTheCurrentSnapshot() {
        val snapshot = OperationsSnapshot(sources = listOf(testSource("a"), testSource("b")))

        val next = OperationsReducer.reduce(
            OperationsUiState(snapshot = snapshot),
            OperationsAction.RunningConflictKeysLoaded(setOf("source:a", "reader-library")),
        )

        assertEquals(setOf("a"), next.workingSourceIds)
    }

    @Test
    fun exportLifecycleTogglesTheWorkingFlagAndPublishesThePayload() {
        val started = OperationsReducer.reduce(
            OperationsUiState(),
            OperationsAction.ExportStarted,
        )
        assertTrue(started.isExportingDiagnostic)

        val succeeded = OperationsReducer.reduce(
            started,
            OperationsAction.ExportSucceeded(message = "exported", payload = "payload"),
        )
        assertEquals("exported", succeeded.message)
        assertEquals("payload", succeeded.diagnosticPayload)
        assertTrue(succeeded.isExportingDiagnostic)

        val finished = OperationsReducer.reduce(succeeded, OperationsAction.ExportFinished)
        assertFalse(finished.isExportingDiagnostic)
        assertEquals("payload", finished.diagnosticPayload)
    }

    @Test
    fun exportFailureOnlyReplacesTheMessage() {
        val state = OperationsUiState(diagnosticPayload = "old", isExportingDiagnostic = true)

        val next = OperationsReducer.reduce(state, OperationsAction.ExportFailed("failed"))

        assertEquals("failed", next.message)
        assertEquals("old", next.diagnosticPayload)
        assertTrue(next.isExportingDiagnostic)
    }

    @Test
    fun dismissalActionsClearOnlyTheirOwnField() {
        val state = OperationsUiState(message = "message", diagnosticPayload = "payload")

        assertNull(OperationsReducer.reduce(state, OperationsAction.MessageShown).message)
        assertNull(
            OperationsReducer.reduce(state, OperationsAction.DiagnosticDismissed).diagnosticPayload,
        )
        assertEquals(
            "action",
            OperationsReducer.reduce(state, OperationsAction.MessageSet("action")).message,
        )
    }
}
