package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent as DomainInboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The store is the seam where the real sync status reaches the page and where the
 * manual refresh actually calls the sync. Both are asserted here, not in the page.
 */
class InboxStoreSyncTest {

    @Test
    fun liveSyncStatusLandsInStateAndAFinishedRunReloadsThePage() = runTest {
        val port = FakeSyncPort()
        val dependencies = FakeInboxDependencies(sync = port)
        val store = InboxStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        assertEquals(1, dependencies.loadCalls)
        assertEquals(InboxLoadPhase.Ready, store.state.value.phase)

        port.emit(InboxSyncStatus(running = true))
        runCurrent()
        assertEquals(true, store.state.value.sync?.running)
        // A running pass alone does not re-read the database.
        assertEquals(1, dependencies.loadCalls)

        port.emit(InboxSyncStatus(running = false, lastSuccessLabel = "刚刚", upserted = 2))
        runCurrent()
        assertFalse(store.state.value.sync!!.running)
        assertEquals("上次同步 刚刚", store.state.value.syncStatusLabel)
        // The pass wrote rows, so the first page is re-read from the repository.
        assertEquals(2, dependencies.loadCalls)

        store.dispatch(InboxEvent.SyncNow)
        runCurrent()
        assertEquals(1, port.syncCalls)

        store.stop()
    }

    @Test
    fun manualRefreshDoesNothingWithoutASyncPort() = runTest {
        val dependencies = FakeInboxDependencies(sync = null)
        val store = InboxStore(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(InboxEvent.SyncNow)
        runCurrent()

        assertEquals(null, store.state.value.sync)
        assertTrue(dependencies.loadCalls >= 1)
        store.stop()
    }
}

private class FakeSyncPort : InboxSyncPort {
    private val mutableStatus = MutableStateFlow(InboxSyncStatus())
    override val status: Flow<InboxSyncStatus> = mutableStatus
    var syncCalls: Int = 0

    fun emit(value: InboxSyncStatus) {
        mutableStatus.value = value
    }

    override suspend fun syncNow(): Result<Unit> {
        syncCalls += 1
        return Result.success(Unit)
    }
}

private class FakeInboxDependencies(
    override val sync: InboxSyncPort?,
) : InboxDependencies {
    var loadCalls: Int = 0

    override suspend fun loadPage(
        filter: InboxFilterKind,
        anchor: ai.saniou.thread.domain.paging.PageAnchor,
        limit: Int,
    ): Result<InboxPageData> {
        loadCalls += 1
        return Result.success(
            InboxPageData(
                items = emptyList(),
                totalCount = 0,
                counts = InboxFilterCounts(),
            ),
        )
    }

    override suspend fun counts(): Result<InboxFilterCounts> =
        Result.success(InboxFilterCounts())

    override suspend fun markRead(id: String, sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(filter: InboxFilterKind): Result<Unit> =
        Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: DomainInboxEvent): Result<Unit> = Result.success(Unit)

    override suspend fun muteSources(): Result<List<InboxMuteSource>> =
        Result.success(emptyList())

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        Result.success(Unit)
}
