package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.usecase.activity.ClearCompletedActivitiesUseCase
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.activity.ObserveActivityCenterUseCase
import ai.saniou.thread.feature.FakeActivityCenterRepository
import ai.saniou.thread.feature.runAppViewModelTest
import ai.saniou.thread.feature.FakeAppProductActionExecutor
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Adapter tests for [ActivityCenterViewModel]: the production constructor builds the holder,
 * the adapter exposes its state and forwards filter/query events verbatim.
 */
class ActivityCenterViewModelTest {

    @Test
    fun exposesTheHolderSnapshotAndDefaults() = runAppViewModelTest {
        val harness = ActivityCenterViewModelHarness()

        val viewModel = harness.createViewModel()
        assertEquals(ActivityCenterContract.Filter.ATTENTION, viewModel.state.value.filter)
        assertEquals("", viewModel.state.value.query)

        runCurrent()
        assertEquals(ActivityCenterSnapshot(), viewModel.state.value.snapshot)
    }

    @Test
    fun filterAndQueryEventsAreForwardedToTheHolder() = runAppViewModelTest {
        val viewModel = ActivityCenterViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(ActivityCenterContract.Event.FilterChanged(ActivityCenterContract.Filter.DRAFTS))
        assertEquals(ActivityCenterContract.Filter.DRAFTS, viewModel.state.value.filter)

        viewModel.onEvent(ActivityCenterContract.Event.QueryChanged("draft"))
        assertEquals("draft", viewModel.state.value.query)
    }

    @Test
    fun clearCompletedGoesThroughTheInjectedRepository() = runAppViewModelTest {
        val harness = ActivityCenterViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(ActivityCenterContract.Event.ClearCompleted)
        runCurrent()

        assertEquals(1, harness.repository.clearCalls)
    }
}

private class ActivityCenterViewModelHarness(
    val repository: FakeActivityCenterRepository = FakeActivityCenterRepository(),
) {
    fun createViewModel(): ActivityCenterViewModel = ActivityCenterViewModel(
        observeActivityCenter = ObserveActivityCenterUseCase(repository),
        executeProductAction = ExecuteProductActionUseCase(FakeAppProductActionExecutor()),
        clearCompletedActivities = ClearCompletedActivitiesUseCase(repository),
    )
}
