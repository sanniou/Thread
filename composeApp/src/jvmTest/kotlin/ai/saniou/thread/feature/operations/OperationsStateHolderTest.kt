package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.feature.operations.OperationsContract.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OperationsStateHolderTest {

    @Test
    fun collectsTheSnapshotAndDerivesWorkingSourceIds() = runTest {
        val harness = OperationsHarness(backgroundScope)
        harness.snapshot.value = OperationsSnapshot(sources = listOf(testSource("a"), testSource("b")))
        harness.keys.value = setOf("source:a", "diagnostic-export")
        runCurrent()

        assertEquals(listOf("a", "b"), harness.state.snapshot.sources.map { it.id })
        assertEquals(setOf("a"), harness.state.workingSourceIds)
    }

    @Test
    fun filtersAreReducedIntoState() = runTest {
        val harness = OperationsHarness(backgroundScope)

        harness.holder.onEvent(Event.FilterChanged(OperationsContract.Filter.READER))

        assertEquals(OperationsContract.Filter.READER, harness.state.filter)
    }

    @Test
    fun retryExecutesASourceRefreshWithKind() = runTest {
        val harness = OperationsHarness(backgroundScope)
        val source = testSource("a")

        harness.holder.onEvent(Event.Retry(source))
        runCurrent()

        assertEquals(
            listOf(
                ProductActionRequest(
                    ProductActionType.REFRESH_SOURCE,
                    sourceId = "a",
                    sourceKind = ContentSourceKind.FORUM,
                ),
            ),
            harness.requests,
        )
        assertEquals("done", harness.state.message)
    }

    @Test
    fun clearingADiagnosticUsesTheSourceDiagnosticAction() = runTest {
        val harness = OperationsHarness(backgroundScope)

        harness.holder.onEvent(Event.ClearDiagnostic("source-a"))
        runCurrent()

        assertEquals(
            listOf(
                ProductActionRequest(
                    ProductActionType.CLEAR_SOURCE_DIAGNOSTIC,
                    sourceId = "source-a",
                ),
            ),
            harness.requests,
        )
    }

    @Test
    fun exportSuccessPublishesPayloadAndResetsTheWorkingFlag() = runTest {
        val harness = OperationsHarness(backgroundScope)
        harness.result = {
            Result.success(ProductActionResult(message = "exported", output = "payload"))
        }

        harness.holder.onEvent(Event.ExportDiagnostic)
        runCurrent()

        assertEquals("exported", harness.state.message)
        assertEquals("payload", harness.state.diagnosticPayload)
        assertFalse(harness.state.isExportingDiagnostic)
    }

    @Test
    fun exportFailureUsesTheFallbackResolvedMessageAndResetsTheFlag() = runTest {
        val harness = OperationsHarness(backgroundScope)
        harness.result = { Result.failure(IllegalStateException()) }

        harness.holder.onEvent(Event.ExportDiagnostic)
        runCurrent()

        assertEquals("export-failed", harness.state.message)
        assertFalse(harness.state.isExportingDiagnostic)
    }

    @Test
    fun exportFailurePrefersTheThrowableMessage() = runTest {
        val harness = OperationsHarness(backgroundScope)
        harness.result = { Result.failure(IllegalStateException("offline")) }

        harness.holder.onEvent(Event.ExportDiagnostic)
        runCurrent()

        assertEquals("offline", harness.state.message)
    }

    @Test
    fun concurrentExportRequestsAreGated() = runTest {
        val harness = OperationsHarness(backgroundScope)
        val gate = CompletableDeferred<Result<ProductActionResult>>()
        harness.exportGate = gate

        harness.holder.onEvent(Event.ExportDiagnostic)
        runCurrent()
        assertTrue(harness.state.isExportingDiagnostic)
        assertEquals(1, harness.requests.size)

        harness.holder.onEvent(Event.ExportDiagnostic)
        runCurrent()
        assertEquals(1, harness.requests.size)

        gate.complete(Result.success(ProductActionResult("exported", output = "payload")))
        runCurrent()
        assertFalse(harness.state.isExportingDiagnostic)
        assertEquals("payload", harness.state.diagnosticPayload)
    }

    @Test
    fun retryFailureFallsBackToTheActionFailedMessage() = runTest {
        val harness = OperationsHarness(backgroundScope)
        harness.result = { Result.failure(IllegalStateException()) }

        harness.holder.onEvent(Event.Retry(testSource("a")))
        runCurrent()

        assertEquals("action-failed", harness.state.message)
    }

    @Test
    fun messagesAndDiagnosticsCanBeDismissed() = runTest {
        val harness = OperationsHarness(backgroundScope)
        harness.result = {
            Result.success(ProductActionResult(message = "exported", output = "payload"))
        }
        harness.holder.onEvent(Event.ExportDiagnostic)
        runCurrent()
        assertEquals("payload", harness.state.diagnosticPayload)

        harness.holder.onEvent(Event.DiagnosticDismissed)
        assertNull(harness.state.diagnosticPayload)

        harness.holder.onEvent(Event.MessageShown)
        assertNull(harness.state.message)
    }
}

internal fun testSource(
    id: String,
    kind: ContentSourceKind = ContentSourceKind.FORUM,
    state: SourceOperationalState = SourceOperationalState.READY,
) = SourceHealth(
    id = id,
    name = "Source $id",
    kind = kind,
    state = state,
    enabled = true,
    primaryItemCount = 0,
)

private class OperationsHarness(scope: CoroutineScope) {
    val snapshot = MutableStateFlow(OperationsSnapshot())
    val keys = MutableStateFlow<Set<String>>(emptySet())
    val requests = mutableListOf<ProductActionRequest>()
    var result: (ProductActionRequest) -> Result<ProductActionResult> = {
        Result.success(ProductActionResult("done"))
    }
    var exportGate: CompletableDeferred<Result<ProductActionResult>>? = null

    val holder = OperationsStateHolder(
        dependencies = OperationsDependencies(
            observeOperations = { snapshot },
            runningConflictKeys = keys,
            executeProductAction = { request ->
                requests += request
                exportGate?.await() ?: result(request)
            },
            texts = OperationsTextResolver { text ->
                when (text) {
                    OperationsText.ActionFailed -> "action-failed"
                    OperationsText.DiagnosticExportFailed -> "export-failed"
                }
            },
        ),
        scope = scope,
    )

    val state: OperationsUiState get() = holder.state.value
}
