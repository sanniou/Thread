package ai.saniou.reader.workflow.articledetail

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.usecase.reader.GetArticleUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.ToggleArticleBookmarkUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** The narrow dependency set of the article detail screen. */
data class ArticleDetailDependencies(
    val articleId: String,
    val getArticle: GetArticleUseCase,
    val getFeedSource: GetFeedSourceUseCase,
    val toggleArticleBookmark: ToggleArticleBookmarkUseCase,
    val contentGraph: ContentGraphRepository,
    val updateWorkspaceSession: UpdateWorkspaceSessionUseCase,
    /** Injected so workspace timestamps are deterministic in tests. */
    val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
)

/**
 * Owns article detail orchestration: initial load, retry, optimistic bookmark toggling and
 * reader chrome (font size, overflow menu).
 *
 * It also owns the screen's page-side collaborators: the related-content pager, the content
 * graph rebuild once the article is available, and the workspace last-content bookkeeping.
 *
 * A load token makes stale completions harmless: only the newest load may write article or
 * error state, so an in-flight retry can never be overwritten by an older response.
 */
class ArticleDetailStateHolder(
    private val dependencies: ArticleDetailDependencies,
    private val scope: CoroutineScope,
) {

    private val _state = MutableStateFlow(ArticleDetailUiState())
    val state: StateFlow<ArticleDetailUiState> = _state.asStateFlow()

    private val _effects = Channel<ArticleDetailContract.Effect>(Channel.BUFFERED)
    val effects: Flow<ArticleDetailContract.Effect> = _effects.receiveAsFlow()

    private val graphReference = ContentReference(
        kind = ContentReferenceKind.ARTICLE,
        id = dependencies.articleId,
    )
    private val contentReference = RestorableContentReference(
        kind = RestorableContentKind.ARTICLE,
        id = dependencies.articleId,
        workspace = WorkspaceDestination.READER,
    )

    private var loadToken = 0

    init {
        scope.launch {
            dispatch(
                ArticleDetailAction.RelatedPagingChanged(
                    dependencies.contentGraph.getRelated(graphReference),
                ),
            )
        }
        scope.launch { markLastContent() }
        scope.launch {
            state
                .map { it.article?.id }
                .distinctUntilChanged()
                .collect { articleId ->
                    if (articleId != null) dependencies.contentGraph.rebuild(graphReference)
                }
        }
        load()
    }

    fun onEvent(event: ArticleDetailContract.Event) {
        when (event) {
            ArticleDetailContract.Event.OnToggleBookmark -> toggleBookmark()
            ArticleDetailContract.Event.OnRetry -> load()
            ArticleDetailContract.Event.OnClose -> close()
            is ArticleDetailContract.Event.OnChangeFontSize ->
                dispatch(ArticleDetailAction.FontSizeChanged(event.scale))

            is ArticleDetailContract.Event.OnToggleMenu ->
                dispatch(ArticleDetailAction.MenuExpandedChanged(event.expanded))
        }
    }

    private fun load() {
        val token = ++loadToken
        scope.launch {
            dispatch(ArticleDetailAction.LoadStarted)
            try {
                val article = dependencies.getArticle(dependencies.articleId)
                val sourceName = article?.let { loaded ->
                    dependencies.getFeedSource(loaded.feedSourceId)?.name
                }
                if (token == loadToken) {
                    dispatch(ArticleDetailAction.ArticleLoaded(article, sourceName))
                }
            } catch (error: Exception) {
                if (token == loadToken) {
                    dispatch(ArticleDetailAction.LoadFailed(error))
                }
            }
        }
    }

    private fun toggleBookmark() {
        val currentArticle = state.value.article ?: return
        scope.launch {
            try {
                // Optimistic update; the use case flips the stored flag.
                val newStatus = !currentArticle.isBookmarked
                dispatch(ArticleDetailAction.BookmarkChanged(newStatus))
                dependencies.toggleArticleBookmark(currentArticle.id, !newStatus)
            } catch (error: Exception) {
                dispatch(ArticleDetailAction.BookmarkFailed(currentArticle, error))
            }
        }
    }

    /** Clears the workspace pointer before signalling the navigation, matching the old order. */
    private fun close() {
        scope.launch {
            clearLastContent()
            _effects.send(ArticleDetailContract.Effect.NavigateBack)
        }
    }

    private suspend fun markLastContent() {
        dependencies.updateWorkspaceSession { current ->
            current.copy(
                lastContent = contentReference.copy(workspace = current.destination),
                updatedAtEpochMillis = dependencies.clock(),
            )
        }
    }

    private suspend fun clearLastContent() {
        dependencies.updateWorkspaceSession { current ->
            val lastContent = current.lastContent
            if (lastContent?.kind == contentReference.kind &&
                lastContent.id == contentReference.id
            ) {
                current.copy(
                    lastContent = null,
                    updatedAtEpochMillis = dependencies.clock(),
                )
            } else {
                current
            }
        }
    }

    private fun dispatch(action: ArticleDetailAction) {
        _state.update { ArticleDetailReducer.reduce(it, action) }
    }
}
