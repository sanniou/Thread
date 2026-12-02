package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionDanger
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.feature.activity.ActivityCenterContract.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityCenterStateHolderTest {

    @Test
    fun collectsTheSnapshotAndRunningConflictKeys() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val snapshot = ActivityCenterSnapshot(items = listOf(testActivityItem("a")))
        harness.snapshot.value = snapshot
        harness.keys.value = setOf("source:one")
        runCurrent()

        assertEquals(snapshot, harness.state.snapshot)
        assertEquals(setOf("source:one"), harness.state.runningConflictKeys)
    }

    @Test
    fun filtersAndQueriesAreReducedIntoState() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val longQuery = "q".repeat(200)

        harness.holder.onEvent(Event.FilterChanged(ActivityCenterContract.Filter.RUNNING))
        harness.holder.onEvent(Event.QueryChanged(longQuery))

        assertEquals(ActivityCenterContract.Filter.RUNNING, harness.state.filter)
        assertEquals(160, harness.state.query.length)
    }

    @Test
    fun normalActionsExecuteImmediately() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val request = ProductActionRequest(ProductActionType.REFRESH_SOURCE, sourceId = "source-a")
        harness.result = { Result.success(ProductActionResult("refreshed")) }

        harness.holder.onEvent(Event.Execute(request))
        runCurrent()

        assertEquals(listOf(request), harness.requests)
        assertEquals("refreshed", harness.state.message)
        assertNull(harness.state.pendingDangerAction)
    }

    @Test
    fun successWithOutputPublishesTheOutputDialogTitle() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val request = ProductActionRequest(ProductActionType.EXPORT_DIAGNOSTIC)
        harness.result = {
            Result.success(
                ProductActionResult(
                    message = "exported",
                    output = "payload",
                ),
            )
        }

        harness.holder.onEvent(Event.Execute(request))
        runCurrent()

        assertEquals("exported", harness.state.message)
        assertEquals("EXPORT DIAGNOSTIC", harness.state.outputTitle)
        assertEquals("payload", harness.state.outputPayload)
    }

    @Test
    fun dangerousActionsWaitForConfirmation() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val request = ProductActionRequest(ProductActionType.IMPORT_USER_DATA)
        assertEquals(ProductActionDanger.CAUTION, request.danger)

        harness.holder.onEvent(Event.Execute(request))
        runCurrent()
        assertTrue(harness.requests.isEmpty())
        assertEquals(request, harness.state.pendingDangerAction)

        harness.holder.onEvent(Event.ConfirmDangerAction)
        runCurrent()
        assertEquals(listOf(request), harness.requests)
        assertNull(harness.state.pendingDangerAction)
    }

    @Test
    fun dismissingAConfirmationNeverExecutes() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val request = ProductActionRequest(ProductActionType.IMPORT_USER_DATA)

        harness.holder.onEvent(Event.Execute(request))
        harness.holder.onEvent(Event.DismissDangerAction)
        runCurrent()

        assertTrue(harness.requests.isEmpty())
        assertNull(harness.state.pendingDangerAction)
    }

    @Test
    fun aConflictKeyGatesExecution() = runTest {
        val harness = ActivityHarness(backgroundScope)
        harness.keys.value = setOf("source:source-a")
        runCurrent()
        val request = ProductActionRequest(ProductActionType.REFRESH_SOURCE, sourceId = "source-a")

        harness.holder.onEvent(Event.Execute(request))
        runCurrent()

        assertTrue(harness.requests.isEmpty())
    }

    @Test
    fun failurePrefersTheThrowableMessage() = runTest {
        val harness = ActivityHarness(backgroundScope)
        harness.result = { Result.failure(IllegalStateException("offline")) }

        harness.holder.onEvent(Event.Execute(testRefreshRequest()))
        runCurrent()

        assertEquals("offline", harness.state.message)
    }

    @Test
    fun failureWithoutAMessageUsesTheResolver() = runTest {
        val harness = ActivityHarness(backgroundScope)
        harness.result = { Result.failure(IllegalStateException()) }

        harness.holder.onEvent(Event.Execute(testRefreshRequest()))
        runCurrent()

        assertEquals("action-failed", harness.state.message)
    }

    @Test
    fun clearCompletedRunsTheUseCaseAndShowsItsMessage() = runTest {
        val harness = ActivityHarness(backgroundScope)

        harness.holder.onEvent(Event.ClearCompleted)
        runCurrent()

        assertEquals(1, harness.clearCalls)
        assertEquals("cleared", harness.state.message)
    }

    @Test
    fun dismissingTheOutputAndMessagesClearsThem() = runTest {
        val harness = ActivityHarness(backgroundScope)
        harness.holder.onEvent(Event.Execute(testRefreshRequest()))
        runCurrent()
        assertEquals("refresh-done", harness.state.message)

        harness.holder.onEvent(Event.DismissOutput)
        assertNull(harness.state.outputPayload)
        assertNull(harness.state.outputTitle)

        harness.holder.onEvent(Event.MessageShown)
        assertNull(harness.state.message)
    }

    @Test
    fun confirmationIsClosedWhenTheActionStartsEvenWithoutConflictingKeys() = runTest {
        val harness = ActivityHarness(backgroundScope)
        val gate = CompletableDeferred<Result<ProductActionResult>>()
        harness.executeGate = gate
        val request = ProductActionRequest(ProductActionType.IMPORT_USER_DATA)

        harness.holder.onEvent(Event.Execute(request))
        harness.holder.onEvent(Event.ConfirmDangerAction)
        runCurrent()

        assertNull(harness.state.pendingDangerAction)
        gate.complete(Result.success(ProductActionResult("done")))
        runCurrent()
        assertEquals("done", harness.state.message)
    }
}

private fun testRefreshRequest() = ProductActionRequest(
    ProductActionType.REFRESH_SOURCE,
    sourceId = "source-a",
)

internal fun testActivityItem(
    id: String,
    state: ActivityState = ActivityState.READY,
    kind: ActivityKind = ActivityKind.REFRESH,
    title: String = "title-$id",
    summary: String = "summary-$id",
    sourceId: String? = "source-a",
) = ActivityItem(
    id = id,
    kind = kind,
    state = state,
    title = title,
    summary = summary,
    occurredAtEpochMillis = 1L,
    sourceId = sourceId,
)

private class ActivityHarness(scope: CoroutineScope) {
    val snapshot = MutableStateFlow(ActivityCenterSnapshot())
    val keys = MutableStateFlow<Set<String>>(emptySet())
    val requests = mutableListOf<ProductActionRequest>()
    var result: (ProductActionRequest) -> Result<ProductActionResult> =
        { Result.success(ProductActionResult("refresh-done")) }
    var executeGate: CompletableDeferred<Result<ProductActionResult>>? = null
    var clearCalls = 0

    val holder = ActivityCenterStateHolder(
        dependencies = ActivityCenterDependencies(
            observeActivityCenter = { snapshot },
            runningConflictKeys = keys,
            executeProductAction = { request ->
                requests += request
                executeGate?.await() ?: result(request)
            },
            clearCompletedActivities = { clearCalls += 1 },
            texts = ActivityCenterTextResolver { text ->
                when (text) {
                    ActivityCenterText.ActionFailed -> "action-failed"
                    ActivityCenterText.CompletedCleared -> "cleared"
                }
            },
        ),
        scope = scope,
    )

    val state: ActivityCenterUiState get() = holder.state.value
}
