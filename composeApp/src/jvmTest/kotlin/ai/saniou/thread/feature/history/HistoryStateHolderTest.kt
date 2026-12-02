package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.feature.history.HistoryContract.Event
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryStateHolderTest {

    @Test
    fun localizedDateLabelsAreLoadedIntoState() = runTest {
        val harness = HistoryHarness(backgroundScope)
        assertEquals(HistoryUiState.DEFAULT_TODAY_LABEL, harness.state.todayLabel)

        runCurrent()

        assertEquals("TODAY", harness.state.todayLabel)
        assertEquals("YESTERDAY", harness.state.yesterdayLabel)
    }

    @Test
    fun filterChangesAreReducedAndRestartPaging() = runTest {
        val harness = HistoryHarness(backgroundScope)
        harness.collectPaging(backgroundScope)

        runCurrent()
        assertEquals(listOf<String?>(null), harness.requests)

        harness.holder.onEvent(Event.FilterChanged("post"))
        runCurrent()
        assertEquals(listOf(null, "post"), harness.requests)
        assertEquals("post", harness.state.typeFilter)

        harness.holder.onEvent(Event.FilterChanged("article"))
        runCurrent()
        assertEquals(listOf(null, "post", "article"), harness.requests)
        assertEquals("article", harness.state.typeFilter)
    }

    @Test
    fun settingTheSameFilterDoesNotDuplicateTheTypeFilterInState() = runTest {
        val harness = HistoryHarness(backgroundScope)

        harness.holder.onEvent(Event.FilterChanged("post"))
        harness.holder.onEvent(Event.FilterChanged("post"))

        assertEquals("post", harness.state.typeFilter)
    }

    @Test
    fun reducerKeepsPagingFlowIdentityWhenLabelsChange() {
        val paging = flowOf(PagingData.empty<HistoryUiItem>())
        val state = HistoryUiState(historyItems = paging)

        val next = HistoryReducer.reduce(
            state,
            HistoryAction.DateLabelsLoaded(today = "T", yesterday = "Y"),
        )

        assertSame(paging, next.historyItems)
        assertEquals("T", next.todayLabel)
        assertEquals("Y", next.yesterdayLabel)
    }

    @Test
    fun dateLabelUsesTodayYesterdayAndIsoFallbacks() {
        val now = LocalDateTime(2026, 2, 10, 12, 0)
        val zone = TimeZone.UTC

        assertEquals(
            "TODAY",
            historyDateLabel(
                Instant.parse("2026-02-10T08:00:00Z"),
                now,
                zone,
                todayLabel = "TODAY",
                yesterdayLabel = "YESTERDAY",
            ),
        )
        assertEquals(
            "YESTERDAY",
            historyDateLabel(
                Instant.parse("2026-02-09T23:30:00Z"),
                now,
                zone,
                todayLabel = "TODAY",
                yesterdayLabel = "YESTERDAY",
            ),
        )
        assertEquals(
            "2026-02-08",
            historyDateLabel(
                Instant.parse("2026-02-08T10:00:00Z"),
                now,
                zone,
                todayLabel = "TODAY",
                yesterdayLabel = "YESTERDAY",
            ),
        )
        assertEquals(
            "2026-03-05",
            historyDateLabel(
                Instant.parse("2026-03-05T00:00:00Z"),
                now,
                zone,
                todayLabel = "TODAY",
                yesterdayLabel = "YESTERDAY",
            ),
        )
    }

    @Test
    fun newYearsDayFallsBackToTheIsoDateForThePreviousYear() {
        // The old formatter only recognized yesterday when year and dayOfYear-1 matched,
        // so December 31 of the previous year is rendered as an ISO date.
        assertEquals(
            "2025-12-31",
            historyDateLabel(
                Instant.parse("2025-12-31T10:00:00Z"),
                LocalDateTime(2026, 1, 1, 8, 0),
                TimeZone.UTC,
                todayLabel = "TODAY",
                yesterdayLabel = "YESTERDAY",
            ),
        )
    }
}

private class HistoryHarness(scope: CoroutineScope) {
    val requests = mutableListOf<String?>()

    val holder = HistoryStateHolder(
        dependencies = HistoryDependencies(
            getHistory = { typeFilter ->
                requests += typeFilter
                flowOf(PagingData.empty<HistoryItem>())
            },
            texts = HistoryTextResolver { text ->
                when (text) {
                    HistoryText.Today -> "TODAY"
                    HistoryText.Yesterday -> "YESTERDAY"
                }
            },
            now = { Instant.parse("2026-02-10T12:00:00Z") },
            timeZone = { TimeZone.UTC },
        ),
        scope = scope,
    )

    val state: HistoryUiState get() = holder.state.value

    /** Collects the state-owned paging flow so the cached pager actually starts. */
    fun collectPaging(scope: CoroutineScope) {
        scope.launch {
            holder.state
                .map { it.historyItems }
                .distinctUntilChanged()
                .collectLatest { paging -> paging.collect { } }
        }
    }
}
