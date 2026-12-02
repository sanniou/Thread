package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.model.history.HistoryItem
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

sealed interface HistoryUiItem {
    data class DateSeparator(val date: String) : HistoryUiItem
    data class Item(val history: HistoryItem) : HistoryUiItem
}

/**
 * The single immutable UI state of the History screen.
 *
 * The paging flow is part of the state so the screen renders from one object; transitions are
 * produced only by [HistoryReducer].
 */
data class HistoryUiState(
    /** `null` means "all types". */
    val typeFilter: String? = null,
    val historyItems: Flow<PagingData<HistoryUiItem>> = emptyFlow(),
    val todayLabel: String = DEFAULT_TODAY_LABEL,
    val yesterdayLabel: String = DEFAULT_YESTERDAY_LABEL,
) {
    companion object {
        const val DEFAULT_TODAY_LABEL = "Today"
        const val DEFAULT_YESTERDAY_LABEL = "Yesterday"
    }
}
