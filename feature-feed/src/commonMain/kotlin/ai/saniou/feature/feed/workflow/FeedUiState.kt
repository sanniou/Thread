package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshTaskState

/**
 * The single immutable state of the unified feed screen.
 *
 * Transitions are produced only by [FeedReducer]; the holders never mutate this object.
 * Paging stays a separate stable flow ([FeedTimelineStateHolder.timeline]) because the screen
 * calls `refresh()` on one `LazyPagingItems` instance; replacing the flow would invalidate it.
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
)
