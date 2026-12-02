package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.model.workspace.ReaderWorkspaceState
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.refresh.RefreshStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderStateHolderTest {

    @Test
    fun restoredSessionAppliesSelectionFilterAndQuery() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"))
        harness.workspace.session.value = WorkspaceSession(
            reader = ReaderWorkspaceState(
                feedSourceId = "source-1",
                articleFilter = "UNREAD",
                searchQuery = "kotlin",
            ),
        )

        val holder = harness.create(backgroundScope)
        runCurrent()

        val state = holder.state.value
        assertEquals("source-1", state.selectedFeedSourceId)
        assertEquals(ArticleFilter.UNREAD, state.articleFilter)
        assertEquals("kotlin", state.searchQuery)
        assertEquals(listOf("source-1"), state.feedSources.map { it.id })
    }

    @Test
    fun sourceSelectionPersistsTheWorkspaceSlice() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"), testFeedSource("source-2"))
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnSelectFeedSource("source-2"))
        runCurrent()

        assertEquals("source-2", holder.state.value.selectedFeedSourceId)
        assertEquals("source-2", harness.workspace.session.value.reader.feedSourceId)
        assertEquals(READER_NOW_EPOCH_MILLIS, harness.workspace.session.value.updatedAtEpochMillis)
    }

    @Test
    fun filterChangePersistsAndRequestsTheFlaggedPager() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"))
        val holder = harness.create(backgroundScope)
        backgroundScope.launch { holder.state.value.articles.collect {} }
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS)

        holder.onEvent(ReaderContract.Event.OnFilterChanged(ArticleFilter.UNREAD))
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS)

        val call = harness.repository.pagingCalls.last()
        assertEquals(false, call.isRead)
        assertNull(call.isBookmarked)
        assertEquals("UNREAD", harness.workspace.session.value.reader.articleFilter)
    }

    @Test
    fun bookmarkedFilterRequestsOnlyBookmarkedArticles() = runTest {
        val harness = ReaderHarness()
        val holder = harness.create(backgroundScope)
        backgroundScope.launch { holder.state.value.articles.collect {} }
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS)

        holder.onEvent(ReaderContract.Event.OnFilterChanged(ArticleFilter.BOOKMARKED))
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS)

        val call = harness.repository.pagingCalls.last()
        assertEquals(true, call.isBookmarked)
        assertNull(call.isRead)
    }

    @Test
    fun queryChangeRebuildsThePagerOnlyAfterDebounce() = runTest {
        val harness = ReaderHarness()
        val holder = harness.create(backgroundScope)
        backgroundScope.launch { holder.state.value.articles.collect {} }
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS)
        val callsBefore = harness.repository.pagingCalls.size

        holder.onEvent(ReaderContract.Event.OnSearchQueryChanged("kot"))
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS - 1)
        assertEquals(callsBefore, harness.repository.pagingCalls.size)

        advance(1)
        assertEquals(callsBefore + 1, harness.repository.pagingCalls.size)
        assertEquals("kot", harness.repository.pagingCalls.last().query)
    }

    @Test
    fun initialStateCarriesTheArticlesPagingFlow() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"))
        val holder = harness.create(backgroundScope)

        // The paging flow is one field of the state snapshot, not a parallel holder property.
        val paging = holder.state.value.articles
        backgroundScope.launch { paging.collect {} }
        advance(ReaderArticlesStateHolder.QUERY_DEBOUNCE_MILLIS)

        val call = harness.repository.pagingCalls.last()
        assertEquals("", call.query)
        assertNull(call.isRead)
        assertNull(call.isBookmarked)
    }

    @Test
    fun unrelatedStateChangesKeepTheArticlesFlowIdentity() = runTest {
        val harness = ReaderHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()
        val paging = holder.state.value.articles

        holder.onEvent(ReaderContract.Event.OnMessageShown)
        holder.onEvent(ReaderContract.Event.OnDismissDialog)

        assertSame(paging, holder.state.value.articles)
    }

    @Test
    fun refreshFailureSetsErrorAndSettlesRefreshingFlag() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"))
        harness.executor.handler = { Result.failure(IllegalStateException("boom")) }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnRefreshFeedSource("source-1"))
        runCurrent()

        assertEquals("boom", assertNotNull(holder.state.value.error).message)
        assertFalse(holder.state.value.feedSources.single().isRefreshing)
        assertEquals(ProductActionType.REFRESH_SOURCE, harness.executor.requests.single().type)
        assertEquals("source-1", harness.executor.requests.single().sourceId)
    }

    @Test
    fun refreshAllMarksEverySourceUntilTheActionCompletes() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"), testFeedSource("source-2"))
        val gate = CompletableDeferred<Unit>()
        harness.executor.handler = {
            gate.await()
            Result.success(ProductActionResult(message = "ok"))
        }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnRefreshAll)
        runCurrent()
        assertTrue(holder.state.value.feedSources.all { it.isRefreshing })

        gate.complete(Unit)
        runCurrent()
        assertTrue(holder.state.value.feedSources.none { it.isRefreshing })
        assertEquals(ProductActionType.REFRESH_ALL_READERS, harness.executor.requests.single().type)
    }

    @Test
    fun retryAfterFailureClearsThePreviousError() = runTest {
        val harness = ReaderHarness()
        harness.repository.setSources(testFeedSource("source-1"))
        harness.executor.handler = { Result.failure(IllegalStateException("boom")) }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnRefreshFeedSource("source-1"))
        runCurrent()
        assertNotNull(holder.state.value.error)

        harness.executor.handler = { Result.success(ProductActionResult(message = "ok")) }
        holder.onEvent(ReaderContract.Event.OnRefreshFeedSource("source-1"))
        runCurrent()
        assertNull(holder.state.value.error)
    }

    @Test
    fun savingASourceAddsItClosesTheDialogAndRefreshesIt() = runTest {
        val harness = ReaderHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()
        val source = testFeedSource("new-source")

        holder.onEvent(ReaderContract.Event.OnSaveSource(source))
        runCurrent()

        assertEquals(listOf(source), harness.repository.addedSources)
        assertFalse(holder.state.value.isDialogShown)
        assertEquals(ProductActionType.REFRESH_SOURCE, harness.executor.requests.single().type)
        assertEquals("new-source", harness.executor.requests.single().sourceId)
    }

    @Test
    fun saveFailureKeepsTheDialogOpenAndReportsTheError() = runTest {
        val harness = ReaderHarness()
        harness.repository.addHandler = { throw IllegalStateException("save failed") }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnShowAddDialog)
        holder.onEvent(ReaderContract.Event.OnSaveSource(testFeedSource("new-source")))
        runCurrent()

        assertTrue(holder.state.value.isDialogShown)
        assertEquals("save failed", assertNotNull(holder.state.value.error).message)
        assertTrue(harness.executor.requests.isEmpty())
    }

    @Test
    fun deletingASourceForwardsTheIdAndReportsFailure() = runTest {
        val harness = ReaderHarness()
        harness.repository.deleteHandler = { throw IllegalStateException("delete failed") }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnDeleteSource("source-1"))
        runCurrent()

        assertEquals(listOf("source-1"), harness.repository.deletedSourceIds)
        assertEquals("delete failed", assertNotNull(holder.state.value.error).message)
    }

    @Test
    fun markingAnArticleReadForwardsTheFlagAndReportsFailure() = runTest {
        val harness = ReaderHarness()
        harness.repository.markReadHandler = { _, _ -> throw IllegalStateException("mark failed") }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnMarkArticleAsRead("article-1", true))
        runCurrent()

        assertEquals(listOf("article-1" to true), harness.repository.readMarks)
        assertEquals("mark failed", assertNotNull(holder.state.value.error).message)
    }

    @Test
    fun exportSuccessOpensTheTransferDialogWithThePayload() = runTest {
        val harness = ReaderHarness()
        harness.executor.handler = {
            Result.success(ProductActionResult(message = "ok", output = "<opml/>"))
        }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnExportSubscriptions(ReaderSubscriptionFormat.OPML))
        runCurrent()

        val dialog = assertNotNull(holder.state.value.transferDialog)
        assertEquals("<opml/>", dialog.payload)
        assertFalse(dialog.isImport)
        assertFalse(holder.state.value.isTransferWorking)
        assertEquals(
            ProductActionType.EXPORT_READER_SUBSCRIPTIONS,
            harness.executor.requests.single().type,
        )
        assertEquals(ReaderSubscriptionFormat.OPML, harness.executor.requests.single().readerFormat)
    }

    @Test
    fun exportFailureFallsBackToTheLocalizedMessage() = runTest {
        val harness = ReaderHarness()
        harness.executor.handler = { Result.failure(IllegalStateException()) }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnExportSubscriptions(ReaderSubscriptionFormat.JSON))
        runCurrent()

        assertEquals("export failed", holder.state.value.message)
        assertFalse(holder.state.value.isTransferWorking)
        assertNull(holder.state.value.transferDialog)
    }

    @Test
    fun showImportOpensAnImportDialogThatCanBeDismissed() = runTest {
        val harness = ReaderHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnShowImport(ReaderSubscriptionFormat.JSON))
        val dialog = assertNotNull(holder.state.value.transferDialog)
        assertTrue(dialog.isImport)
        assertEquals(ReaderSubscriptionFormat.JSON, dialog.format)

        holder.onEvent(ReaderContract.Event.OnDismissTransfer)
        assertNull(holder.state.value.transferDialog)
    }

    @Test
    fun importSuccessClosesTheDialogAndShowsTheResultMessage() = runTest {
        val harness = ReaderHarness()
        harness.executor.handler = {
            Result.success(ProductActionResult(message = "Imported 2 sources"))
        }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnShowImport(ReaderSubscriptionFormat.JSON))
        holder.onEvent(ReaderContract.Event.OnImportSubscriptions("[]", ReaderSubscriptionFormat.JSON))
        runCurrent()

        assertEquals("Imported 2 sources", holder.state.value.message)
        assertNull(holder.state.value.transferDialog)
        assertFalse(holder.state.value.isTransferWorking)
        assertEquals("[]", harness.executor.requests.single().payload)
        assertEquals(
            ProductActionType.IMPORT_READER_SUBSCRIPTIONS,
            harness.executor.requests.single().type,
        )
    }

    @Test
    fun refreshDiagnosticsSurfaceOnlyFailedReaderTasks() = runTest {
        val harness = ReaderHarness()
        harness.coordinator.states.value = mapOf(
            "reader:a" to testRefreshTask("reader:a", RefreshStatus.FAILED, 5),
            "forum:b" to testRefreshTask("forum:b", RefreshStatus.FAILED, 9),
            "reader:ok" to testRefreshTask("reader:ok", RefreshStatus.SUCCEEDED, 11),
        )

        val holder = harness.create(backgroundScope)
        runCurrent()

        assertEquals(listOf("reader:a"), holder.state.value.refreshFailures.map { it.key })
    }

    @Test
    fun schedulerStateIsExposedToTheSidebar() = runTest {
        val harness = ReaderHarness()
        harness.scheduler.state.value = ReaderSchedulerState(isRunning = true, dueCount = 3)

        val holder = harness.create(backgroundScope)
        runCurrent()

        assertEquals(3, holder.state.value.scheduler.dueCount)
        assertTrue(holder.state.value.scheduler.isRunning)
    }

    @Test
    fun listPositionIsStoredAndPersisted() = runTest {
        val harness = ReaderHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(ReaderContract.Event.OnListPositionChanged("source-1:ALL:kotlin", 4, 12))
        runCurrent()

        val anchor = ListAnchor("source-1:ALL:kotlin", 4, 12)
        assertEquals(anchor, holder.state.value.listAnchor)
        assertEquals(anchor, harness.workspace.session.value.reader.listAnchor)
    }

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }
}
