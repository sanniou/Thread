package ai.saniou.thread.domain.usecase.reader

import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.usecase.support.FakeReaderRefreshScheduler
import ai.saniou.thread.domain.usecase.support.FakeReaderRepository
import ai.saniou.thread.domain.usecase.support.feedSource
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReaderSourceUseCasesTest {
    @Test
    fun feedSourcesReturnsRepositoryFlow() = runTest {
        val expected = listOf(feedSource())
        val repository = FakeReaderRepository().apply { feedSourcesFlow = flowOf(expected) }

        val result = GetFeedSourcesUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
    }

    @Test
    fun feedSourceReturnsRepositoryValue() = runTest {
        val expected = feedSource(id = "f8")
        val repository = FakeReaderRepository().apply { storedFeedSource = expected }

        assertEquals(expected, GetFeedSourceUseCase(repository)("f8"))
    }

    @Test
    fun addFeedSourceForwardsEntity() = runTest {
        val repository = FakeReaderRepository()
        val source = feedSource(id = "f2", name = "新订阅")

        AddFeedSourceUseCase(repository)(source)

        assertEquals(listOf(source), repository.addedFeedSources)
    }

    @Test
    fun updateFeedSourceForwardsEntity() = runTest {
        val repository = FakeReaderRepository()
        val source = feedSource(id = "f3", name = "改名订阅")

        UpdateFeedSourceUseCase(repository)(source)

        assertEquals(listOf(source), repository.updatedFeedSources)
    }

    @Test
    fun deleteFeedSourceForwardsId() = runTest {
        val repository = FakeReaderRepository()

        DeleteFeedSourceUseCase(repository)("f4")

        assertEquals(listOf("f4"), repository.deletedFeedSourceIds)
    }

    @Test
    fun exportSubscriptionsForwardsFormatAndReturnsPayload() = runTest {
        val repository = FakeReaderRepository().apply { exportResult = Result.success("<opml/>") }

        val result = ExportReaderSubscriptionsUseCase(repository)(ReaderSubscriptionFormat.OPML)

        assertEquals("<opml/>", result.getOrThrow())
        assertEquals(listOf(ReaderSubscriptionFormat.OPML), repository.exportFormats)
    }

    @Test
    fun importSubscriptionsForwardsPayloadAndFormat() = runTest {
        val report = ReaderImportReport(added = 2, feedSourceIds = setOf("f1", "f2"))
        val repository = FakeReaderRepository().apply { importResult = Result.success(report) }

        val result = ImportReaderSubscriptionsUseCase(repository)("{\"feeds\":[]}", ReaderSubscriptionFormat.JSON)

        assertEquals(2, result.getOrThrow().added)
        assertEquals(listOf("{\"feeds\":[]}" to ReaderSubscriptionFormat.JSON), repository.importCalls)
    }

    @Test
    fun importSubscriptionsPropagatesFailure() = runTest {
        val repository = FakeReaderRepository().apply {
            importResult = Result.failure(IllegalArgumentException("bad payload"))
        }

        val result = ImportReaderSubscriptionsUseCase(repository)("oops", ReaderSubscriptionFormat.OPML)

        assertEquals("bad payload", result.exceptionOrNull()?.message)
    }
}

class ReaderRefreshUseCasesTest {
    @Test
    fun refreshAllFeedsDelegatesAndReturnsReport() = runTest {
        val report = ReaderRefreshReport(refreshedSourceIds = setOf("f1"))
        val repository = FakeReaderRepository().apply { refreshAllReport = report }

        val result = RefreshAllFeedsUseCase(repository)()

        assertEquals(report, result)
        assertEquals(1, repository.refreshAllCount)
    }

    @Test
    fun refreshFeedSourceDefaultsToForceRefresh() = runTest {
        val repository = FakeReaderRepository()

        RefreshFeedSourceUseCase(repository)("f1")

        assertEquals(listOf("f1" to true), repository.refreshFeedCalls)
    }

    @Test
    fun refreshFeedSourceForwardsExplicitForceFlag() = runTest {
        val repository = FakeReaderRepository()

        RefreshFeedSourceUseCase(repository)("f1", forceRefresh = false)

        assertEquals(listOf("f1" to false), repository.refreshFeedCalls)
    }

    @Test
    fun refreshFeedSourcePropagatesFailure() = runTest {
        val repository = FakeReaderRepository().apply {
            refreshResult = Result.failure(IllegalStateException("network down"))
        }

        val result = RefreshFeedSourceUseCase(repository)("f1")

        assertEquals("network down", result.exceptionOrNull()?.message)
    }

    @Test
    fun observeSchedulerExposesSchedulerState() = runTest {
        val scheduler = FakeReaderRefreshScheduler()

        val state = ObserveReaderSchedulerUseCase(scheduler)()

        assertSame(scheduler.state, state)
        assertEquals(false, state.value.isRunning)
    }

    @Test
    fun refreshDueFeedsUsesSchedulerAndReturnsReport() = runTest {
        val report = ReaderRefreshReport(refreshedSourceIds = setOf("f1", "f2"))
        val scheduler = FakeReaderRefreshScheduler().apply { this.report = report }

        val result = RefreshDueReaderFeedsUseCase(scheduler)()

        assertEquals(report, result)
        assertEquals(1, scheduler.refreshCount)
    }

    @Test
    fun refreshDueFeedsSurfacesFailureReport() = runTest {
        val report = ReaderRefreshReport(failures = mapOf("f1" to "timeout"))
        val scheduler = FakeReaderRefreshScheduler().apply { this.report = report }

        val result = RefreshDueReaderFeedsUseCase(scheduler)()

        assertTrue(!result.isSuccess)
        assertEquals(mapOf("f1" to "timeout"), result.failures)
    }
}
