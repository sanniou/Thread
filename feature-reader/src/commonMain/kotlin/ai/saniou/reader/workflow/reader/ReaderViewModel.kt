package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.reader.AddFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.DeleteFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.GetArticleCountsUseCase
import ai.saniou.thread.domain.usecase.reader.GetArticlesUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourcesUseCase
import ai.saniou.thread.domain.usecase.reader.MarkArticleAsReadUseCase
import ai.saniou.thread.domain.usecase.reader.ObserveReaderSchedulerUseCase
import ai.saniou.thread.domain.usecase.reader.UpdateFeedSourceUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.paging.PagingData
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager lifecycle/scope adapter.
 *
 * Constructor parameters are unchanged so the existing Kodein factory keeps resolving this
 * ViewModel; all behavior lives in [ReaderStateHolder] and its three concern holders.
 */
class ReaderViewModel(
    private val getFeedSourcesUseCase: GetFeedSourcesUseCase,
    private val getArticlesUseCase: GetArticlesUseCase,
    private val addFeedSourceUseCase: AddFeedSourceUseCase,
    private val updateFeedSourceUseCase: UpdateFeedSourceUseCase,
    private val deleteFeedSourceUseCase: DeleteFeedSourceUseCase,
    private val markArticleAsReadUseCase: MarkArticleAsReadUseCase,
    private val executeProductAction: ExecuteProductActionUseCase,
    private val getArticleCountsUseCase: GetArticleCountsUseCase,
    private val observeRefreshDiagnostics: ObserveRefreshDiagnosticsUseCase,
    private val observeScheduler: ObserveReaderSchedulerUseCase,
    observeWorkspaceSession: ObserveWorkspaceSessionUseCase,
    private val updateWorkspaceSession: UpdateWorkspaceSessionUseCase,
) : ScreenModel {

    private val sessionPersister = ReaderSessionPersister(updateWorkspaceSession, screenModelScope)

    private val holder = ReaderStateHolder(
        sources = ReaderSourcesDependencies(
            getFeedSources = getFeedSourcesUseCase,
            getArticleCounts = getArticleCountsUseCase,
            observeScheduler = observeScheduler,
            observeRefreshDiagnostics = observeRefreshDiagnostics,
            observeWorkspaceSession = observeWorkspaceSession,
            sessionPersister = sessionPersister,
        ),
        articles = ReaderArticlesDependencies(
            getArticles = getArticlesUseCase,
            markArticleAsRead = markArticleAsReadUseCase,
        ),
        actions = ReaderActionsDependencies(
            addFeedSource = addFeedSourceUseCase,
            updateFeedSource = updateFeedSourceUseCase,
            deleteFeedSource = deleteFeedSourceUseCase,
            executeProductAction = executeProductAction,
            sessionPersister = sessionPersister,
            messages = readerTransferMessages(),
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<ReaderUiState> = holder.state

    /** Stable paging flow consumed by the reader list. */
    val articles: Flow<PagingData<Article>> = holder.articles

    fun onEvent(event: ReaderContract.Event) = holder.onEvent(event)
}
