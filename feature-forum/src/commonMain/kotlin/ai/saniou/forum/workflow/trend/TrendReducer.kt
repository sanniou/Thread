package ai.saniou.forum.workflow.trend

import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.source.TrendSource
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the Trend screen, including async completions. */
sealed interface TrendAction {
    data class SourcesLoaded(val sources: List<TrendSource>) : TrendAction
    data class SourceSelected(
        val source: TrendSource,
        val tabs: List<TrendTab>,
    ) : TrendAction

    data class TabSelected(val tab: TrendTab) : TrendAction
    data class DateSelected(val dayOffset: Int) : TrendAction
    data class Refreshed(val refreshId: Long) : TrendAction
    data class NotInterestedStarted(val topicId: String) : TrendAction
    data class NotInterestedFinished(val topicId: String) : TrendAction
    data class NotInterestedSucceeded(val topicId: String) : TrendAction

    /**
     * Installs the trend paging flow. Dispatched by the holder with a flow it built; the
     * reducer only copies it into state and never collects or launches anything.
     */
    data class PagingFlowChanged(
        val trendPaging: Flow<PagingData<TrendItem>>,
    ) : TrendAction
}

/**
 * Pure, synchronous transitions for the Trend screen.
 *
 * Selecting a source or a tab resets the client-side dismissal set and any in-flight
 * dismissals, exactly like the pre-refactor ViewModel.
 */
object TrendReducer {
    fun reduce(state: TrendUiState, action: TrendAction): TrendUiState = when (action) {
        is TrendAction.SourcesLoaded -> state.copy(availableSources = action.sources)

        is TrendAction.SourceSelected -> state.copy(
            selectedSource = action.source,
            availableTabs = action.tabs,
            selectedTab = action.tabs.firstOrNull(),
            trendParams = state.trendParams.copy(dayOffset = 0, refreshId = 0),
            dismissedTopicIds = emptySet(),
            notInterestedInFlight = emptySet(),
        )

        is TrendAction.TabSelected -> state.copy(
            selectedTab = action.tab,
            trendParams = state.trendParams.copy(refreshId = 0),
            dismissedTopicIds = emptySet(),
            notInterestedInFlight = emptySet(),
        )

        is TrendAction.DateSelected -> state.copy(
            trendParams = state.trendParams.copy(
                dayOffset = action.dayOffset,
                refreshId = 0,
            ),
        )

        is TrendAction.Refreshed -> state.copy(
            trendParams = state.trendParams.copy(refreshId = action.refreshId),
            dismissedTopicIds = emptySet(),
            notInterestedInFlight = emptySet(),
        )

        is TrendAction.NotInterestedStarted -> state.copy(
            notInterestedInFlight = state.notInterestedInFlight + action.topicId,
        )

        is TrendAction.NotInterestedFinished -> state.copy(
            notInterestedInFlight = state.notInterestedInFlight - action.topicId,
        )

        is TrendAction.NotInterestedSucceeded -> state.copy(
            notInterestedInFlight = state.notInterestedInFlight - action.topicId,
            dismissedTopicIds = state.dismissedTopicIds + action.topicId,
        )

        is TrendAction.PagingFlowChanged -> state.copy(trendPaging = action.trendPaging)
    }
}
