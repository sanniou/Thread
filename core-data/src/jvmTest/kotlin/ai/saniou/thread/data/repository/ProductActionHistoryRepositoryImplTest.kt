package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.activity.ProductActionRecord
import ai.saniou.thread.domain.model.activity.ProductActionStatus
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProductActionHistoryRepositoryImplTest {
    @Test
    fun upsertReplacesByIdAndSortsNewestFirst() = runBlocking {
        TestDb().use { db ->
            val repository = ProductActionHistoryRepositoryImpl(SettingsRepositoryImpl(db.database))
            assertTrue(repository.observe().first().isEmpty())

            repository.upsert(record("older", startedAt = 10, status = ProductActionStatus.RUNNING))
            repository.upsert(record("newer", startedAt = 20, status = ProductActionStatus.SUCCEEDED))
            repository.upsert(record("older", startedAt = 10, status = ProductActionStatus.FAILED, message = "boom"))

            val records = repository.observe().first()
            assertEquals(listOf("newer", "older"), records.map(ProductActionRecord::id))
            assertEquals(ProductActionStatus.FAILED, records.last().status)
            assertEquals("boom", records.last().message)
        }
    }

    @Test
    fun historyRetainsOnlyTheNewest120Records() = runBlocking {
        TestDb().use { db ->
            val repository = ProductActionHistoryRepositoryImpl(SettingsRepositoryImpl(db.database))

            (0 until 130).forEach { index ->
                repository.upsert(record("action-$index", startedAt = index.toLong()))
            }

            val records = repository.observe().first()
            assertEquals(120, records.size)
            assertEquals("action-129", records.first().id)
            assertEquals("action-10", records.last().id)
        }
    }

    @Test
    fun clearCompletedKeepsRunningActionsOnly() = runBlocking {
        TestDb().use { db ->
            val repository = ProductActionHistoryRepositoryImpl(SettingsRepositoryImpl(db.database))
            repository.upsert(record("running", startedAt = 1, status = ProductActionStatus.RUNNING))
            repository.upsert(record("ok", startedAt = 2, status = ProductActionStatus.SUCCEEDED))
            repository.upsert(record("failed", startedAt = 3, status = ProductActionStatus.FAILED))

            repository.clearCompleted()

            assertEquals(listOf("running"), repository.observe().first().map(ProductActionRecord::id))
        }
    }

    @Test
    fun corruptPersistedPayloadIsTreatedAsEmptyHistory() = runBlocking {
        TestDb().use { db ->
            val settings = SettingsRepositoryImpl(db.database)
            settings.saveValue("product_action_history_v1", "not-json")
            val repository = ProductActionHistoryRepositoryImpl(settings)

            assertTrue(repository.observe().first().isEmpty())

            repository.upsert(record("fresh", startedAt = 5))
            assertEquals(listOf("fresh"), repository.observe().first().map(ProductActionRecord::id))
        }
    }

    private fun record(
        id: String,
        startedAt: Long,
        status: ProductActionStatus = ProductActionStatus.RUNNING,
        message: String? = null,
    ) = ProductActionRecord(
        id = id,
        type = ProductActionType.REFRESH_SOURCE,
        conflictKey = id,
        label = "Refresh $id",
        status = status,
        startedAtEpochMillis = startedAt,
        finishedAtEpochMillis = if (status == ProductActionStatus.RUNNING) null else startedAt + 1,
        sourceId = "nmb",
        message = message,
    )
}
