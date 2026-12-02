package ai.saniou.forum.workflow.trend

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.source.TrendSource
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable UI state of the Trend screen.
 *
 * @property dismissedTopicIds topic ids dismissed via「不感兴趣」within this session
 * (client-side paging filter)
 * @property notInterestedInFlight topic ids whose dismissal request is in flight
 * @property trendPaging paging flow for the trend list. The holder installs one stable
 * instance via [TrendAction.PagingFlowChanged] and swaps the pager inside it when source, tab,
 * date or refresh change, so `collectAsLazyPagingItems()` keeps one instance.
 */
data class TrendUiState(
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val selectedSource: TrendSource? = null,
    val selectedTab: TrendTab? = null,
    val trendParams: TrendParams = TrendParams(),
    val availableSources: List<TrendSource> = emptyList(),
    val availableTabs: List<TrendTab> = emptyList(),
    val dismissedTopicIds: Set<String> = emptySet(),
    val notInterestedInFlight: Set<String> = emptySet(),
    val trendPaging: Flow<PagingData<TrendItem>> = emptyFlow(),
)
