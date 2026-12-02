package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.feature.history.HistoryContract.Event
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.insertSeparators
import androidx.paging.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** User-facing strings the History holder needs; resolved by the composition root. */
sealed interface HistoryText {
    data object Today : HistoryText
    data object Yesterday : HistoryText
}

fun interface HistoryTextResolver {
    suspend fun resolve(text: HistoryText): String
}

/**
 * The narrow dependency set of the History screen. Nothing here is a service locator:
 * every collaborator is passed by the composition root.
 */
data class HistoryDependencies(
    val getHistory: (typeFilter: String?) -> Flow<PagingData<HistoryItem>>,
    val texts: HistoryTextResolver,
    /** Injectable for tests; production uses the system clock/time zone. */
    val now: () -> Instant = { Clock.System.now() },
    val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
)

/**
 * Owns History orchestration: type-filter paging, date-separator insertion and localized labels.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [HistoryReducer].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryStateHolder(
    private val dependencies: HistoryDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    init {
        scope.launch {
            dispatch(
                HistoryAction.DateLabelsLoaded(
                    today = dependencies.texts.resolve(HistoryText.Today),
                    yesterday = dependencies.texts.resolve(HistoryText.Yesterday),
                ),
            )
        }

        val historyItems = _state
            .map { it.typeFilter }
            .distinctUntilChanged()
            .flatMapLatest { type -> dependencies.getHistory(type) }
            .map { pagingData -> pagingData.map { HistoryUiItem.Item(it) } }
            .map { pagingData ->
                // Labels are resolved once per emitted page: insertSeparators is not suspend.
                val labels = _state.value
                pagingData.insertSeparators { before: HistoryUiItem.Item?, after: HistoryUiItem.Item? ->
                    if (after == null) {
                        return@insertSeparators null
                    }

                    if (before == null) {
                        return@insertSeparators HistoryUiItem.DateSeparator(
                            getDateLabel(after.history.accessTime, labels),
                        )
                    }

                    val beforeDate = getDateLabel(before.history.accessTime, labels)
                    val afterDate = getDateLabel(after.history.accessTime, labels)

                    if (beforeDate != afterDate) {
                        HistoryUiItem.DateSeparator(afterDate)
                    } else {
                        null
                    }
                }
            }
            .cachedIn(scope)
        dispatch(HistoryAction.HistoryItemsReplaced(historyItems))
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.FilterChanged -> dispatch(HistoryAction.FilterChanged(event.type))
        }
    }

    private fun dispatch(action: HistoryAction) {
        _state.update { HistoryReducer.reduce(it, action) }
    }

    private fun getDateLabel(instant: Instant, labels: HistoryUiState): String {
        val timeZone = dependencies.timeZone()
        return historyDateLabel(
            accessTime = instant,
            now = dependencies.now().toLocalDateTime(timeZone),
            timeZone = timeZone,
            todayLabel = labels.todayLabel,
            yesterdayLabel = labels.yesterdayLabel,
        )
    }
}

/**
 * Pure date grouping label used by the separator transform: today/yesterday, otherwise ISO date.
 * Exposed internally so the calendar boundaries can be tested without paging infrastructure.
 */
internal fun historyDateLabel(
    accessTime: Instant,
    now: LocalDateTime,
    timeZone: TimeZone,
    todayLabel: String,
    yesterdayLabel: String,
): String {
    val date = accessTime.toLocalDateTime(timeZone)

    return if (date.year == now.year && date.dayOfYear == now.dayOfYear) {
        todayLabel
    } else if (date.year == now.year && date.dayOfYear == now.dayOfYear - 1) {
        yesterdayLabel
    } else {
        val month = date.month.ordinal + 1
        "${date.year}-${month.toString().padStart(2, '0')}-${date.day.toString().padStart(2, '0')}"
    }
}
