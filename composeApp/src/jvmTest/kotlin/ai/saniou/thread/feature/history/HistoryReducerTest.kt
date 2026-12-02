package ai.saniou.thread.feature.history

import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class HistoryReducerTest {

    @Test
    fun filterChangeOnlyTouchesTheTypeFilter() {
        val next = HistoryReducer.reduce(
            HistoryUiState(todayLabel = "T"),
            HistoryAction.FilterChanged("article"),
        )

        assertEquals("article", next.typeFilter)
        assertEquals("T", next.todayLabel)
    }

    @Test
    fun nullFilterMeansAllTypes() {
        val next = HistoryReducer.reduce(
            HistoryUiState(typeFilter = "post"),
            HistoryAction.FilterChanged(null),
        )

        assertNull(next.typeFilter)
    }

    @Test
    fun dateLabelsAreAppliedIndependently() {
        val next = HistoryReducer.reduce(
            HistoryUiState(),
            HistoryAction.DateLabelsLoaded(today = "Heute", yesterday = "Gestern"),
        )

        assertEquals("Heute", next.todayLabel)
        assertEquals("Gestern", next.yesterdayLabel)
    }

    @Test
    fun pagingReplacementKeepsLabelsAndFilter() {
        val paging = flowOf(PagingData.empty<HistoryUiItem>())
        val state = HistoryUiState(typeFilter = "post", todayLabel = "T", yesterdayLabel = "Y")

        val next = HistoryReducer.reduce(state, HistoryAction.HistoryItemsReplaced(paging))

        assertSame(paging, next.historyItems)
        assertEquals("post", next.typeFilter)
        assertEquals("T", next.todayLabel)
        assertEquals("Y", next.yesterdayLabel)
    }
}
