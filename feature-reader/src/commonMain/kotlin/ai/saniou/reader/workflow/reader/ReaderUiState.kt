package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshTaskState
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable state of the reader screen.
 *
 * Every field is rendered directly by [ReaderPage] and its children. Transitions are produced
 * only by [ReaderReducer]; the holders never mutate this object.
 *
 * @property articles paging flow for the article list. The holder installs one stable instance
 * via [ReaderAction.ArticlesPagingChanged] and swaps the pager inside it when the source,
 * debounced query or filter changes, so `collectAsLazyPagingItems()` keeps one instance.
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
    val articles: Flow<PagingData<Article>> = emptyFlow(),
)
