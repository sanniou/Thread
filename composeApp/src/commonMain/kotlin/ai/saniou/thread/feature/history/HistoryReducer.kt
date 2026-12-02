package ai.saniou.thread.feature.history

import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the History screen, including async completions. */
sealed interface HistoryAction {
    data class FilterChanged(val type: String?) : HistoryAction
    data class DateLabelsLoaded(val today: String, val yesterday: String) : HistoryAction
    data class HistoryItemsReplaced(
        val items: Flow<PagingData<HistoryUiItem>>,
    ) : HistoryAction
}

/**
 * Pure, synchronous state transitions for History.
 *
 * No coroutines, paging collection, repositories or Compose here: given the same state and
 * action the result is always identical, which is what makes the screen cheap to test.
 */
object HistoryReducer {

    fun reduce(state: HistoryUiState, action: HistoryAction): HistoryUiState = when (action) {
        is HistoryAction.FilterChanged -> state.copy(typeFilter = action.type)

        is HistoryAction.DateLabelsLoaded -> state.copy(
            todayLabel = action.today,
            yesterdayLabel = action.yesterday,
        )

        is HistoryAction.HistoryItemsReplaced -> state.copy(historyItems = action.items)
    }
}
