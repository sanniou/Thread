package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.operations.ObserveOperationsUseCase
import ai.saniou.thread.feature.FakeOperationsRepository
import ai.saniou.thread.feature.runAppViewModelTest
import ai.saniou.thread.feature.FakeAppProductActionExecutor
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Adapter tests for [OperationsViewModel]: the snapshot is exposed from the holder, the filter
 * event is forwarded, and diagnostic export goes through the injected executor.
 */
class OperationsViewModelTest {

    @Test
    fun exposesTheHolderSnapshotAndDefaultFilter() = runAppViewModelTest {
        val harness = OperationsViewModelHarness()

        val viewModel = harness.createViewModel()
        assertEquals(OperationsContract.Filter.ALL, viewModel.state.value.filter)

        runCurrent()
        assertEquals(harness.repository.snapshot.value, viewModel.state.value.snapshot)
    }

    @Test
    fun filterEventsAreForwardedToTheHolder() = runAppViewModelTest {
        val viewModel = OperationsViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(OperationsContract.Event.FilterChanged(OperationsContract.Filter.READER))
        assertEquals(OperationsContract.Filter.READER, viewModel.state.value.filter)
    }

    @Test
    fun diagnosticExportGoesThroughTheInjectedExecutor() = runAppViewModelTest {
        val harness = OperationsViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(OperationsContract.Event.ExportDiagnostic)
        runCurrent()

        assertEquals(1, harness.executor.requests.size)
        assertEquals(false, viewModel.state.value.isExportingDiagnostic)
    }
}

private class OperationsViewModelHarness(
    val repository: FakeOperationsRepository = FakeOperationsRepository(),
    val executor: FakeAppProductActionExecutor = FakeAppProductActionExecutor(),
) {
    fun createViewModel(): OperationsViewModel = OperationsViewModel(
        observeOperations = ObserveOperationsUseCase(repository),
        executeProductAction = ExecuteProductActionUseCase(executor),
    )
}
