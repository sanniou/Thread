package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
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
class InboxStoreV2SyncTest {

    @Test
    fun liveSyncStatusLandsInStateAndAFinishedRunReloadsThePage() = runTest {
        val port = FakeSyncPort()
        val dependencies = FakeInboxDependencies(sync = port)
        val store = InboxStoreV2(dependencies, backgroundScope)

        store.start()
        runCurrent()
        assertEquals(1, dependencies.loadCalls)
        assertEquals(InboxLoadPhaseV2.Ready, store.state.value.phase)

        port.emit(InboxSyncStatusV2(running = true))
        runCurrent()
        assertEquals(true, store.state.value.sync?.running)
        // A running pass alone does not re-read the database.
        assertEquals(1, dependencies.loadCalls)

        port.emit(InboxSyncStatusV2(running = false, lastSuccessLabel = "刚刚", upserted = 2))
        runCurrent()
        assertFalse(store.state.value.sync!!.running)
        assertEquals("上次同步 刚刚", store.state.value.syncStatusLabel)
        // The pass wrote rows, so the first page is re-read from the repository.
        assertEquals(2, dependencies.loadCalls)

        store.dispatch(InboxEventV2.SyncNow)
        runCurrent()
        assertEquals(1, port.syncCalls)

        store.stop()
    }

    @Test
    fun manualRefreshDoesNothingWithoutASyncPort() = runTest {
        val dependencies = FakeInboxDependencies(sync = null)
        val store = InboxStoreV2(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.SyncNow)
        runCurrent()

        assertEquals(null, store.state.value.sync)
        assertTrue(dependencies.loadCalls >= 1)
        store.stop()
    }
}

private class FakeSyncPort : InboxSyncPortV2 {
    private val mutableStatus = MutableStateFlow(InboxSyncStatusV2())
    override val status: Flow<InboxSyncStatusV2> = mutableStatus
    var syncCalls: Int = 0

    fun emit(value: InboxSyncStatusV2) {
        mutableStatus.value = value
    }

    override suspend fun syncNow(): Result<Unit> {
        syncCalls += 1
        return Result.success(Unit)
    }
}

private class FakeInboxDependencies(
    override val sync: InboxSyncPortV2?,
) : InboxDependenciesV2 {
    var loadCalls: Int = 0

    override suspend fun loadPage(
        filter: InboxFilterKindV2,
        anchor: ai.saniou.thread.domain.paging.PageAnchor,
        limit: Int,
    ): Result<InboxPageDataV2> {
        loadCalls += 1
        return Result.success(
            InboxPageDataV2(
                items = emptyList(),
                totalCount = 0,
                counts = InboxFilterCounts(),
            ),
        )
    }

    override suspend fun counts(): Result<InboxFilterCounts> =
        Result.success(InboxFilterCounts())

    override suspend fun markRead(id: String, sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit> =
        Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: InboxEvent): Result<Unit> = Result.success(Unit)

    override suspend fun muteSources(): Result<List<InboxMuteSourceV2>> =
        Result.success(emptyList())

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        Result.success(Unit)
}
