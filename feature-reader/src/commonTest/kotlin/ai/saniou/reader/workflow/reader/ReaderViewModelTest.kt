package ai.saniou.reader.workflow.reader

import ai.saniou.reader.workflow.runViewModelTest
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
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [ReaderViewModel]: the production constructor wires the holder's ports,
 * the initial state comes from the holder, and events are forwarded without extra behavior.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {

    @Test
    fun exposesTheHolderInitialStateAndSources() = runViewModelTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("feed-1", "Feed 1"))
        harness.repository.setCounts("feed-1", unread = 2, total = 5)

        val viewModel = harness.createViewModel()
        runCurrent()

        val state = viewModel.state.value
        assertEquals(listOf("feed-1"), state.feedSources.map { it.id })
        assertEquals(2 to 5, state.articleCounts["feed-1"])
        assertEquals("", state.searchQuery)
        assertEquals(ArticleFilter.ALL, state.articleFilter)
        assertFalse(state.isDialogShown)
    }

    @Test
    fun addDialogEventsAreForwardedToTheHolder() = runViewModelTest {
        val viewModel = ReaderHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(ReaderContract.Event.OnShowAddDialog)
        assertTrue(viewModel.state.value.isDialogShown)

        viewModel.onEvent(ReaderContract.Event.OnDismissDialog)
        assertFalse(viewModel.state.value.isDialogShown)
    }

    @Test
    fun filterAndQueryEventsReachTheHolderWithoutAdapterLogic() = runViewModelTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("feed-1"))

        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(ReaderContract.Event.OnFilterChanged(ArticleFilter.UNREAD))
        viewModel.onEvent(ReaderContract.Event.OnSearchQueryChanged("kotlin"))
        runCurrent()

        assertEquals(ArticleFilter.UNREAD, viewModel.state.value.articleFilter)
        assertEquals("kotlin", viewModel.state.value.searchQuery)
    }
}

/**
 * Constructs the production adapter from the same fakes the holder harness uses. The VM builds
 * its own session persister on `screenModelScope`; no page/DI code is involved.
 */
private fun ReaderHarness.createViewModel(): ReaderViewModel = ReaderViewModel(
    getFeedSourcesUseCase = GetFeedSourcesUseCase(repository),
    getArticlesUseCase = GetArticlesUseCase(repository),
    addFeedSourceUseCase = AddFeedSourceUseCase(repository),
    updateFeedSourceUseCase = UpdateFeedSourceUseCase(repository),
    deleteFeedSourceUseCase = DeleteFeedSourceUseCase(repository),
    markArticleAsReadUseCase = MarkArticleAsReadUseCase(repository),
    executeProductAction = ExecuteProductActionUseCase(executor),
    getArticleCountsUseCase = GetArticleCountsUseCase(repository),
    observeRefreshDiagnostics = ObserveRefreshDiagnosticsUseCase(coordinator),
    observeScheduler = ObserveReaderSchedulerUseCase(scheduler),
    observeWorkspaceSession = ObserveWorkspaceSessionUseCase(workspace),
    updateWorkspaceSession = UpdateWorkspaceSessionUseCase(workspace),
    now = now,
)
