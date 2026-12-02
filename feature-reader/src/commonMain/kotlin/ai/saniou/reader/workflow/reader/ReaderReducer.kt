package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.model.workspace.ReaderWorkspaceState
import ai.saniou.thread.domain.refresh.RefreshStatus
import ai.saniou.thread.domain.refresh.RefreshTaskState
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/**
 * Everything that can happen to the reader screen: user intents and async completions alike.
 *
 * User intents are dispatched by [ReaderActionsStateHolder] / [ReaderArticlesStateHolder];
 * completion actions carry the already-resolved payload so the reducer stays synchronous.
 */
sealed interface ReaderAction {

    /** Restored workspace selection: source, filter, query and list anchor. */
    data class SessionRestored(val session: ReaderWorkspaceState) : ReaderAction

    /** Source list plus per-source unread/total counts. */
    data class SourcesLoaded(
        val sources: List<FeedSource>,
        val counts: Map<String, Pair<Int, Int>>,
    ) : ReaderAction

    data class SchedulerChanged(val scheduler: ReaderSchedulerState) : ReaderAction

    /** Raw refresh diagnostics map; the reducer keeps only failed reader tasks. */
    data class RefreshDiagnosticsChanged(val tasks: Map<String, RefreshTaskState>) : ReaderAction

    data class FeedSourceSelected(val id: String?) : ReaderAction
    data class ArticleFilterChanged(val filter: ArticleFilter) : ReaderAction
    data class SearchQueryChanged(val query: String) : ReaderAction
    data class ListAnchorChanged(val anchor: ListAnchor) : ReaderAction

    /**
     * Installs the article paging flow. Dispatched by the holder with a flow it built; the
     * reducer only copies it into state and never collects or launches anything.
     */
    data class ArticlesPagingChanged(
        val articles: Flow<PagingData<Article>>,
    ) : ReaderAction

    data class SourceDialogShown(val source: FeedSource?) : ReaderAction
    data object SourceDialogDismissed : ReaderAction

    /** Drops a stale operation error so every new attempt starts from a clean surface. */
    data object ErrorCleared : ReaderAction
    data class OperationFailed(val error: AppError) : ReaderAction

    data class SourceRefreshing(val sourceId: String, val isRefreshing: Boolean) : ReaderAction
    data class AllSourcesRefreshing(val isRefreshing: Boolean) : ReaderAction

    data class TransferDialogShown(val dialog: ReaderTransferDialog) : ReaderAction
    data object TransferDismissed : ReaderAction
    data object TransferStarted : ReaderAction
    data class ExportFinished(val dialog: ReaderTransferDialog) : ReaderAction
    data class ImportFinished(val message: String?) : ReaderAction
    data class TransferFailed(val message: String) : ReaderAction

    data object MessageConsumed : ReaderAction
}

/**
 * Pure, synchronous state transitions for the reader screen.
 *
 * No coroutines, repositories, paging collection or Compose here: given the same state and
 * action the result is always identical. That is what makes these transitions cheap to test
 * without any fake.
 */
object ReaderReducer {

    private const val READER_TASK_PREFIX = "reader:"

    fun reduce(state: ReaderUiState, action: ReaderAction): ReaderUiState = when (action) {
        is ReaderAction.SessionRestored -> state.copy(
            selectedFeedSourceId = action.session.feedSourceId,
            searchQuery = action.session.searchQuery,
            articleFilter = action.session.articleFilter.toArticleFilter(),
            listAnchor = action.session.listAnchor,
        )

        is ReaderAction.SourcesLoaded -> {
            // A selected source that disappeared falls back to "all articles", and an anchor
            // recorded for another scope is dropped so the list does not jump to a stale index.
            val selected = state.selectedFeedSourceId?.takeIf { id ->
                action.sources.any { it.id == id }
            }
            state.copy(
                feedSources = action.sources,
                articleCounts = action.counts,
                selectedFeedSourceId = selected,
                listAnchor = state.listAnchor?.takeIf { anchor ->
                    anchor.contextKey.startsWith("${selected ?: "all"}:")
                },
            )
        }

        is ReaderAction.SchedulerChanged -> state.copy(scheduler = action.scheduler)

        is ReaderAction.RefreshDiagnosticsChanged -> state.copy(
            refreshFailures = action.tasks.values
                .filter { it.status == RefreshStatus.FAILED && it.key.startsWith(READER_TASK_PREFIX) }
                .sortedByDescending { it.finishedAtEpochMillis },
        )

        is ReaderAction.FeedSourceSelected -> state.copy(selectedFeedSourceId = action.id)
        is ReaderAction.ArticleFilterChanged -> state.copy(articleFilter = action.filter)
        is ReaderAction.SearchQueryChanged -> state.copy(searchQuery = action.query)
        is ReaderAction.ListAnchorChanged -> state.copy(listAnchor = action.anchor)

        is ReaderAction.ArticlesPagingChanged -> state.copy(articles = action.articles)

        is ReaderAction.SourceDialogShown -> state.copy(
            isDialogShown = true,
            editingSource = action.source,
        )

        ReaderAction.SourceDialogDismissed -> state.copy(
            isDialogShown = false,
            editingSource = null,
        )

        ReaderAction.ErrorCleared -> if (state.error == null) state else state.copy(error = null)
        is ReaderAction.OperationFailed -> state.copy(error = action.error)

        is ReaderAction.SourceRefreshing -> state.copy(
            feedSources = state.feedSources.map { source ->
                if (source.id == action.sourceId) source.copy(isRefreshing = action.isRefreshing) else source
            },
        )

        is ReaderAction.AllSourcesRefreshing -> state.copy(
            feedSources = state.feedSources.map { it.copy(isRefreshing = action.isRefreshing) },
        )

        is ReaderAction.TransferDialogShown -> state.copy(transferDialog = action.dialog)
        ReaderAction.TransferDismissed -> state.copy(transferDialog = null)
        ReaderAction.TransferStarted -> state.copy(isTransferWorking = true)
        is ReaderAction.ExportFinished -> state.copy(
            isTransferWorking = false,
            transferDialog = action.dialog,
        )

        is ReaderAction.ImportFinished -> state.copy(
            isTransferWorking = false,
            transferDialog = null,
            message = action.message,
        )

        is ReaderAction.TransferFailed -> state.copy(
            isTransferWorking = false,
            message = action.message,
        )

        ReaderAction.MessageConsumed -> state.copy(message = null)
    }

    /** Unknown persisted values degrade to the default filter instead of failing restore. */
    private fun String.toArticleFilter(): ArticleFilter =
        runCatching { ArticleFilter.valueOf(this) }.getOrDefault(ArticleFilter.ALL)
}
