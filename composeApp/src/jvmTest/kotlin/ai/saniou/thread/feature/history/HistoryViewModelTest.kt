package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.usecase.history.GetHistoryUseCase
import ai.saniou.thread.feature.FakeHistoryRepository
import ai.saniou.thread.feature.runAppViewModelTest
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Adapter tests for [HistoryViewModel]: the only use case is wired into the holder, whose
 * type filter state the adapter exposes and whose filter event it forwards.
 */
class HistoryViewModelTest {

    @Test
    fun startsWithNoTypeFilter() = runAppViewModelTest {
        val harness = HistoryViewModelHarness()

        val viewModel = harness.createViewModel()
        assertNull(viewModel.state.value.typeFilter)

        backgroundScope.launch {
            viewModel.state
                .map { it.historyItems }
                .distinctUntilChanged()
                .collectLatest { pager -> pager.collect { } }
        }
        runCurrent()
        assertEquals(1, harness.repository.filters.size)
        assertNull(harness.repository.filters.single())
    }

    @Test
    fun filterEventsAreForwardedToTheHolder() = runAppViewModelTest {
        val harness = HistoryViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(HistoryContract.Event.FilterChanged("topic"))
        assertEquals("topic", viewModel.state.value.typeFilter)

        viewModel.onFilterChanged(null)
        assertNull(viewModel.state.value.typeFilter)
    }
}

private class HistoryViewModelHarness(
    val repository: FakeHistoryRepository = FakeHistoryRepository(),
) {
    fun createViewModel(): HistoryViewModel = HistoryViewModel(GetHistoryUseCase(repository))
}
