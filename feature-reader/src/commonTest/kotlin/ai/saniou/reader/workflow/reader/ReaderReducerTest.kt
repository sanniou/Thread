package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.AppErrorType
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.model.workspace.ReaderWorkspaceState
import ai.saniou.thread.domain.refresh.RefreshStatus
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReaderReducerTest {

    @Test
    fun sessionRestoreAppliesSelectionFilterQueryAndAnchor() {
        val anchor = ListAnchor("source-1:UNREAD:kotlin", 4, 12)

        val reduced = ReaderReducer.reduce(
            ReaderUiState(),
            ReaderAction.SessionRestored(
                ReaderWorkspaceState(
                    feedSourceId = "source-1",
                    articleFilter = "UNREAD",
                    searchQuery = "kotlin",
                    listAnchor = anchor,
                ),
            ),
        )

        assertEquals("source-1", reduced.selectedFeedSourceId)
        assertEquals(ArticleFilter.UNREAD, reduced.articleFilter)
        assertEquals("kotlin", reduced.searchQuery)
        assertEquals(anchor, reduced.listAnchor)
    }

    @Test
    fun sessionRestoreFallsBackToAllForUnknownFilter() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(articleFilter = ArticleFilter.BOOKMARKED),
            ReaderAction.SessionRestored(ReaderWorkspaceState(articleFilter = "BROKEN")),
        )

        assertEquals(ArticleFilter.ALL, reduced.articleFilter)
    }

    @Test
    fun sourcesLoadedKeepsSelectionThatStillExists() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(selectedFeedSourceId = "source-1"),
            ReaderAction.SourcesLoaded(
                sources = listOf(testFeedSource("source-1"), testFeedSource("source-2")),
                counts = mapOf("source-1" to (3 to 9)),
            ),
        )

        assertEquals("source-1", reduced.selectedFeedSourceId)
        assertEquals(mapOf("source-1" to (3 to 9)), reduced.articleCounts)
        assertEquals(2, reduced.feedSources.size)
    }

    @Test
    fun sourcesLoadedDropsSelectionThatDisappeared() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(selectedFeedSourceId = "gone"),
            ReaderAction.SourcesLoaded(sources = listOf(testFeedSource("source-1")), counts = emptyMap()),
        )

        assertNull(reduced.selectedFeedSourceId)
    }

    @Test
    fun sourcesLoadedKeepsAnchorFromSameScope() {
        val anchor = ListAnchor("source-1:ALL:kotlin", 2, 0)

        val reduced = ReaderReducer.reduce(
            ReaderUiState(selectedFeedSourceId = "source-1", listAnchor = anchor),
            ReaderAction.SourcesLoaded(sources = listOf(testFeedSource("source-1")), counts = emptyMap()),
        )

        assertEquals(anchor, reduced.listAnchor)
    }

    @Test
    fun sourcesLoadedDropsAnchorFromAnotherScope() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(
                selectedFeedSourceId = "source-1",
                listAnchor = ListAnchor("source-2:ALL:", 2, 0),
            ),
            ReaderAction.SourcesLoaded(sources = listOf(testFeedSource("source-1")), counts = emptyMap()),
        )

        assertNull(reduced.listAnchor)
    }

    @Test
    fun sourcesLoadedKeepsAllArticlesAnchorWhenNothingIsSelected() {
        val anchor = ListAnchor("all:ALL:", 7, 1)

        val reduced = ReaderReducer.reduce(
            ReaderUiState(listAnchor = anchor),
            ReaderAction.SourcesLoaded(sources = emptyList(), counts = emptyMap()),
        )

        assertEquals(anchor, reduced.listAnchor)
    }

    @Test
    fun schedulerChangedReplacesSnapshot() {
        val scheduler = ReaderSchedulerState(isRunning = true, dueCount = 2)

        val reduced = ReaderReducer.reduce(
            ReaderUiState(),
            ReaderAction.SchedulerChanged(scheduler),
        )

        assertEquals(scheduler, reduced.scheduler)
    }

    @Test
    fun refreshDiagnosticsKeepFailedReaderTasksNewestFirst() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(),
            ReaderAction.RefreshDiagnosticsChanged(
                mapOf(
                    "reader:old" to testRefreshTask("reader:old", RefreshStatus.FAILED, 10),
                    "reader:new" to testRefreshTask("reader:new", RefreshStatus.FAILED, 30),
                    "reader:ok" to testRefreshTask("reader:ok", RefreshStatus.SUCCEEDED, 40),
                    "forum:other" to testRefreshTask("forum:other", RefreshStatus.FAILED, 50),
                ),
            ),
        )

        assertEquals(listOf("reader:new", "reader:old"), reduced.refreshFailures.map { it.key })
    }

    @Test
    fun sourceSelectionOnlyChangesTheSelection() {
        val state = ReaderUiState(selectedFeedSourceId = "source-1", searchQuery = "kotlin")

        val reduced = ReaderReducer.reduce(state, ReaderAction.FeedSourceSelected("source-2"))

        assertEquals("source-2", reduced.selectedFeedSourceId)
        assertEquals("kotlin", reduced.searchQuery)
    }

    @Test
    fun filterAndQueryAndAnchorTransitionsAreIndependent() {
        val anchor = ListAnchor("all:ALL:", 1, 2)

        val filtered = ReaderReducer.reduce(
            ReaderUiState(),
            ReaderAction.ArticleFilterChanged(ArticleFilter.BOOKMARKED),
        )
        val searched = ReaderReducer.reduce(filtered, ReaderAction.SearchQueryChanged("  kotlin "))
        val anchored = ReaderReducer.reduce(searched, ReaderAction.ListAnchorChanged(anchor))

        assertEquals(ArticleFilter.BOOKMARKED, anchored.articleFilter)
        assertEquals("  kotlin ", anchored.searchQuery)
        assertEquals(anchor, anchored.listAnchor)
    }

    @Test
    fun dialogShownAndDismissedToggleEditingSource() {
        val source = testFeedSource("source-1")

        val shown = ReaderReducer.reduce(ReaderUiState(), ReaderAction.SourceDialogShown(source))
        assertTrue(shown.isDialogShown)
        assertEquals(source, shown.editingSource)

        val dismissed = ReaderReducer.reduce(shown, ReaderAction.SourceDialogDismissed)
        assertEquals(false, dismissed.isDialogShown)
        assertNull(dismissed.editingSource)
    }

    @Test
    fun clearingACleanErrorKeepsStateIdentity() {
        val state = ReaderUiState()

        assertSame(state, ReaderReducer.reduce(state, ReaderAction.ErrorCleared))
    }

    @Test
    fun clearingAnErrorDropsItWithoutTouchingData() {
        val state = ReaderUiState(
            error = AppError(type = AppErrorType.NETWORK, message = "boom"),
            searchQuery = "kotlin",
        )

        val reduced = ReaderReducer.reduce(state, ReaderAction.ErrorCleared)

        assertNull(reduced.error)
        assertEquals("kotlin", reduced.searchQuery)
    }

    @Test
    fun operationFailureStoresErrorAndKeepsData() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(feedSources = listOf(testFeedSource("source-1"))),
            ReaderAction.OperationFailed(AppError(type = AppErrorType.SERVER, message = "boom")),
        )

        assertEquals("boom", assertNotNull(reduced.error).message)
        assertEquals(1, reduced.feedSources.size)
    }

    @Test
    fun sourceRefreshingOnlyTouchesTheRequestedSource() {
        val state = ReaderUiState(
            feedSources = listOf(testFeedSource("source-1"), testFeedSource("source-2")),
        )

        val reduced = ReaderReducer.reduce(state, ReaderAction.SourceRefreshing("source-1", true))

        assertTrue(reduced.feedSources.first { it.id == "source-1" }.isRefreshing)
        assertEquals(false, reduced.feedSources.first { it.id == "source-2" }.isRefreshing)
    }

    @Test
    fun allSourcesRefreshingTogglesEverySource() {
        val state = ReaderUiState(
            feedSources = listOf(testFeedSource("source-1"), testFeedSource("source-2")),
        )

        val refreshing = ReaderReducer.reduce(state, ReaderAction.AllSourcesRefreshing(true))
        assertTrue(refreshing.feedSources.all { it.isRefreshing })

        val settled = ReaderReducer.reduce(refreshing, ReaderAction.AllSourcesRefreshing(false))
        assertTrue(settled.feedSources.none { it.isRefreshing })
    }

    @Test
    fun transferStartedMarksWorking() {
        val reduced = ReaderReducer.reduce(ReaderUiState(), ReaderAction.TransferStarted)

        assertTrue(reduced.isTransferWorking)
    }

    @Test
    fun exportFinishedStopsWorkingAndOpensDialogWithPayload() {
        val dialog = ReaderTransferDialog(
            format = ReaderSubscriptionFormat.JSON,
            isImport = false,
            payload = "[]",
        )

        val reduced = ReaderReducer.reduce(
            ReaderUiState(isTransferWorking = true),
            ReaderAction.ExportFinished(dialog),
        )

        assertEquals(false, reduced.isTransferWorking)
        assertEquals(dialog, reduced.transferDialog)
    }

    @Test
    fun importFinishedClosesDialogAndShowsMessage() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(
                isTransferWorking = true,
                transferDialog = ReaderTransferDialog(ReaderSubscriptionFormat.OPML, isImport = true),
            ),
            ReaderAction.ImportFinished("Imported 2 sources"),
        )

        assertEquals(false, reduced.isTransferWorking)
        assertNull(reduced.transferDialog)
        assertEquals("Imported 2 sources", reduced.message)
    }

    @Test
    fun transferFailureStopsWorkingAndShowsMessage() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(isTransferWorking = true),
            ReaderAction.TransferFailed("export failed"),
        )

        assertEquals(false, reduced.isTransferWorking)
        assertEquals("export failed", reduced.message)
        assertNull(reduced.transferDialog)
    }

    @Test
    fun messageConsumedClearsMessage() {
        val reduced = ReaderReducer.reduce(
            ReaderUiState(message = "hello"),
            ReaderAction.MessageConsumed,
        )

        assertNull(reduced.message)
    }

    @Test
    fun articlesPagingReplacementIsPureAndKeptByUnrelatedActions() {
        val pager: Flow<PagingData<Article>> = flowOf(PagingData.empty())
        val state = ReaderUiState(selectedFeedSourceId = "source-1", message = "hello")

        val reduced = ReaderReducer.reduce(state, ReaderAction.ArticlesPagingChanged(pager))

        assertSame(pager, reduced.articles)
        assertEquals(state.copy(articles = pager), reduced)
        assertSame(pager, ReaderReducer.reduce(reduced, ReaderAction.MessageConsumed).articles)
        assertSame(emptyFlow<PagingData<Article>>(), ReaderUiState().articles)
    }

}
