package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.state.toAppError
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.usecase.reader.GetArticlesUseCase
import ai.saniou.thread.domain.usecase.reader.MarkArticleAsReadUseCase
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The narrow dependency set of the reader's article list slice. */
data class ReaderArticlesDependencies(
    val getArticles: GetArticlesUseCase,
    val markArticleAsRead: MarkArticleAsReadUseCase,
)

/**
 * Owns the reader's paging flow and read-state writes.
 *
 * The pager is one stable flow built from the shared state (source, debounced query, filter);
 * it is installed into [ReaderUiState.articles] once so the UI keeps a single
 * `LazyPagingItems` instance; a filter/source/query change is a `flatMapLatest` switch inside
 * that flow, exactly as before the refactor.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ReaderArticlesStateHolder(
    private val dependencies: ReaderArticlesDependencies,
    private val scope: CoroutineScope,
    private val store: ReaderStateStore,
) {

    private data class ArticleQuery(
        val sourceId: String?,
        val query: String,
        val filter: ArticleFilter,
    )

    private val articles: Flow<PagingData<Article>> = combine(
        store.state.map { it.selectedFeedSourceId }.distinctUntilChanged(),
        store.state.map { it.searchQuery }.distinctUntilChanged().debounce(QUERY_DEBOUNCE_MILLIS),
        store.state.map { it.articleFilter }.distinctUntilChanged(),
    ) { sourceId, query, filter -> ArticleQuery(sourceId, query, filter) }
        .flatMapLatest { selection ->
            dependencies.getArticles(
                feedSourceId = selection.sourceId,
                query = selection.query,
                isRead = if (selection.filter == ArticleFilter.UNREAD) false else null,
                isBookmarked = if (selection.filter == ArticleFilter.BOOKMARKED) true else null,
            )
        }
        .cachedIn(scope)

    init {
        // One stable flow installed into the single state object; source/query/filter edits
        // swap the pager inside it, so the list keeps one LazyPagingItems instance.
        store.dispatch(ReaderAction.ArticlesPagingChanged(articles))
    }

    /** Marks one article read/unread, clearing the previous error before the attempt. */
    fun markAsRead(id: String, isRead: Boolean) {
        scope.launch {
            store.dispatch(ReaderAction.ErrorCleared)
            try {
                dependencies.markArticleAsRead(id, isRead)
            } catch (error: Exception) {
                store.dispatch(ReaderAction.OperationFailed(error.toAppError()))
            }
        }
    }

    companion object {
        /** Query edits are debounced before the pager is rebuilt. */
        const val QUERY_DEBOUNCE_MILLIS = 300L
    }
}
