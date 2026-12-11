package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * 「稍后读」 over a real in-memory SQLite database.
 *
 * The walk is `createdAt DESC, id ASC`; the tests assert the keyset contract the
 * paging doc requires: no skip and no repeat when rows change between reads, no
 * fabricated `next` on an exactly-full last page, and a count that is its own
 * query rather than `items.size`.
 */
class ReadLaterKeysetPagingTest {

    @Test
    fun saveIsIdempotentOnTheTargetIdentity() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)

            repository.add(item("t1", at = 10)).getOrThrow()
            val updated = repository.add(
                item("t1", at = 20).copy(title = "New title"),
            ).getOrThrow()

            assertEquals(1L, db.database.readLaterQueries.count().executeAsOne())
            assertEquals("New title", updated.title)
            assertEquals(20L, updated.createdAt.toEpochMilliseconds())
        }
    }

    @Test
    fun threePageWalkHasNoDuplicateOrSkippedRow() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..6).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val second = repository.page(after(first), limit = 2)
            val third = repository.page(after(second), limit = 2)

            assertEquals(listOf("t6", "t5"), first.items.targetIds())
            assertEquals(listOf("t4", "t3"), second.items.targetIds())
            assertEquals(listOf("t2", "t1"), third.items.targetIds())
            assertEquals(
                listOf("t6", "t5", "t4", "t3", "t2", "t1"),
                (first.items + second.items + third.items).targetIds(),
            )
            assertNull(third.next)
        }
    }

    @Test
    fun insertingANewerRowBetweenPagesDoesNotShiftTheNextPage() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..6).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            val first = repository.page(PageAnchor.Start, limit = 2)
            repository.add(item("new", at = 100))

            val second = repository.page(after(first), limit = 2)

            assertEquals(listOf("t4", "t3"), second.items.targetIds())
            assertEquals(7L, second.totalItems)
        }
    }

    @Test
    fun deletingARowFromTheFirstPageDoesNotSkipASurvivingRow() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..6).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            val first = repository.page(PageAnchor.Start, limit = 2)
            repository.remove(ReadLaterItem.idOf("nmb", "Topic", "t6")).getOrThrow()

            val second = repository.page(after(first), limit = 2)

            assertEquals(listOf("t4", "t3"), second.items.targetIds())
            assertEquals(5L, second.totalItems)
        }
    }

    @Test
    fun exactlyFullLastPageHasNoNextToken() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..4).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val last = repository.page(after(first), limit = 2)

            assertEquals(listOf("t2", "t1"), last.items.targetIds())
            assertNull(last.next)
            assertFalse(last.hasMore)
            assertEquals(4L, last.totalItems)
        }
    }

    @Test
    fun equalTimestampsKeepTheIdTieBreakAcrossPages() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            listOf("t1", "t2", "t3", "t4").forEach { id -> repository.add(item(id, at = 50)) }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val second = repository.page(after(first), limit = 2)

            assertEquals(4, (first.items + second.items).targetIds().distinct().size)
            assertEquals(
                listOf("t1", "t2", "t3", "t4"),
                (first.items + second.items).targetIds(),
            )
        }
    }

    @Test
    fun totalItemsIsTheCountQueryForEveryPage() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..5).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            val first = repository.page(PageAnchor.Start, limit = 3)
            val second = repository.page(after(first), limit = 3)

            assertEquals(5L, first.totalItems)
            assertEquals(5L, second.totalItems)
            assertEquals(3, first.items.size)
            assertEquals(2, second.items.size)
        }
    }

    @Test
    fun isSavedAndCountFollowWrites() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            assertFalse(repository.isSaved("nmb", "Topic", "t1").first())

            repository.add(item("t1", at = 10)).getOrThrow()

            assertTrue(repository.isSaved("nmb", "Topic", "t1").first())
            assertEquals(1L, repository.observeCount().first())

            repository.remove(ReadLaterItem.idOf("nmb", "Topic", "t1")).getOrThrow()

            assertFalse(repository.isSaved("nmb", "Topic", "t1").first())
            assertEquals(0L, repository.observeCount().first())
        }
    }

    @Test
    fun clearRemovesEveryRowAndMissingRemoveIsNotAnError() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..3).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            repository.remove(ReadLaterItem.idOf("nmb", "Topic", "missing")).getOrThrow()
            assertEquals(3L, db.database.readLaterQueries.count().executeAsOne())

            repository.clear().getOrThrow()

            assertEquals(0L, db.database.readLaterQueries.count().executeAsOne())
        }
    }

    @Test
    fun tokenIsBoundToTheSurfaceAndNeverReusedAcrossQueries() = unitTest {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..3).forEach { index -> repository.add(item("t$index", at = index * 10L)) }

            val first = repository.page(PageAnchor.Start, limit = 1)
            val token = assertNotNull(first.next)

            val mismatch = repository.getPage(
                PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    // A fingerprint from another surface must not address this walk.
                    // (A non-null filter matters: an all-null fingerprint is empty and
                    // would coincide with this surface's own, filterless query.)
                    queryFingerprint = LocalPagingQueries.history("post"),
                ),
            )

            assertIs<StalePageToken>(mismatch.exceptionOrNull())
        }
    }

    private fun after(page: Page<ReadLaterItem>): PageAnchor {
        val token = assertNotNull(page.next, "expected another page")
        assertTrue(page.hasMore)
        return PageAnchor.After(token)
    }

    private suspend fun ReadLaterRepositoryImpl.page(
        anchor: PageAnchor,
        limit: Int,
    ): Page<ReadLaterItem> = getPage(
        PageRequest(
            anchor = anchor,
            limit = limit,
            queryFingerprint = LocalPagingQueries.readLater(),
        ),
    ).getOrThrow()

    private fun List<ReadLaterItem>.targetIds(): List<String> = map(ReadLaterItem::targetId)

    private fun item(targetId: String, at: Long) = ReadLaterItem(
        id = ReadLaterItem.idOf("nmb", "Topic", targetId),
        sourceId = "nmb",
        sourceType = "Topic",
        targetId = targetId,
        title = "Topic $targetId",
        excerpt = "summary $targetId",
        url = null,
        createdAt = Instant.fromEpochMilliseconds(at),
    )
}

/**
 * Runs a suspending test body and always returns [Unit].
 *
 * JUnit4 requires a void test method, and `= runBlocking { … }` would infer the
 * block's own return type; this keeps every `@Test` a `Unit` function without a
 * trailing `Unit` statement.
 */
private fun unitTest(body: suspend () -> Unit): Unit = runBlocking { body() }
