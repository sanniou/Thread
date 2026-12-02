package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshTaskState

/**
 * The single immutable state of the reader screen.
 *
 * Every field is rendered directly by [ReaderPage] and its children. Transitions are produced
 * only by [ReaderReducer]; the holders never mutate this object. Paging stays a separate
 * stable flow (see [ReaderArticlesStateHolder.articles]) because the list needs one pager
 * instance for `collectAsLazyPagingItems`: replacing it would reset the list on every state
 * emission.
 */
data class ReaderUiState(
    val feedSources: List<FeedSource> = emptyList(),
    val selectedFeedSourceId: String? = null,
    val error: AppError? = null,
    val isDialogShown: Boolean = false,
    val editingSource: FeedSource? = null,
    val articleCounts: Map<String, Pair<Int, Int>> = emptyMap(),
    val searchQuery: String = "",
    val articleFilter: ArticleFilter = ArticleFilter.ALL,
    val refreshFailures: List<RefreshTaskState> = emptyList(),
    val scheduler: ReaderSchedulerState = ReaderSchedulerState(),
    val transferDialog: ReaderTransferDialog? = null,
    val isTransferWorking: Boolean = false,
    val message: String? = null,
    val listAnchor: ListAnchor? = null,
)
