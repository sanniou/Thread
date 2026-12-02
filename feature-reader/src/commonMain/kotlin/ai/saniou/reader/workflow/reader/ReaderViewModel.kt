package ai.saniou.reader.workflow.reader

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
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager lifecycle/scope adapter.
 *
 * Constructor parameters match the existing Kodein factory (plus the injected clock); all
 * behavior lives in [ReaderStateHolder] and its three concern holders.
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
    now: () -> Long,
) : ScreenModel {

    private val sessionPersister = ReaderSessionPersister(updateWorkspaceSession, screenModelScope, now)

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

    fun onEvent(event: ReaderContract.Event) = holder.onEvent(event)
}
