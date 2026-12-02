package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshTaskState
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable state of the unified feed screen.
 *
 * Transitions are produced only by [FeedReducer]; the holders never mutate this object.
 *
 * @property timeline paging flow for the unified timeline. The holder installs one stable
 * instance via [FeedAction.TimelinePagingChanged] and swaps the pager *inside* it when the
 * source selection changes, so `collectAsLazyPagingItems()` keeps one `LazyPagingItems` and
 * `refresh()` still targets the current pager.
 */
data class FeedUiState(
    val sources: List<FeedContract.SourceOption> = emptyList(),
    val selectedSourceIds: Set<String> = emptySet(),
    val includeReader: Boolean = true,
    val socialSources: List<FeedContract.SocialSourceOption> = emptyList(),
    val selectedSocialSourceIds: Set<String> = emptySet(),
    val includeSocial: Boolean = true,
    val isRefreshing: Boolean = false,
    val message: String? = null,
    val refreshFailures: List<RefreshTaskState> = emptyList(),
    val listAnchor: ListAnchor? = null,
    val timeline: Flow<PagingData<TimelineItem>> = emptyFlow(),
)
