package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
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
 * Keyset paging of the Inbox over a real in-memory SQLite database.
 *
 * The inbox order is `priority DESC, occurredAt DESC, id ASC`, so the cursor
 * carries three values and the predicate expands to the matching three-branch
 * "strictly after" condition. A new event arriving or an event being deleted
 * between reads must not shift the next page.
 */
class InboxKeysetPagingTest {

    @Test
    fun threePageWalkHasNoDuplicateOrSkippedId() = runBlocking {
        withRepository { repository ->
            (1..6).forEach { index -> repository.upsert(event("e$index", occurredAt = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val second = repository.keysetPage(after(first), limit = 2)
            val third = repository.keysetPage(after(second), limit = 2)

            assertEquals(listOf("e6", "e5"), first.items.ids())
            assertEquals(listOf("e4", "e3"), second.items.ids())
            assertEquals(listOf("e2", "e1"), third.items.ids())
            assertEquals(
                listOf("e6", "e5", "e4", "e3", "e2", "e1"),
                (first.items + second.items + third.items).ids(),
            )
            assertNull(third.next)
        }
    }

    @Test
    fun insertingANewerEventBetweenPagesDoesNotShiftTheNextPage() = runBlocking {
        withRepository { repository ->
            (1..6).forEach { index -> repository.upsert(event("e$index", occurredAt = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            // A freshly synced event is newer than everything loaded: an offset
            // read would now re-read e5.
            repository.upsert(event("fresh", occurredAt = 100))

            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("e4", "e3"), second.items.ids())
            assertEquals(7L, second.totalItems)
        }
    }

    @Test
    fun deletingARowFromTheFirstPageDoesNotSkipASurvivingRow() = runBlocking {
        withRepository { repository ->
            (1..6).forEach { index -> repository.upsert(event("e$index", occurredAt = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            repository.delete("e6")

            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("e4", "e3"), second.items.ids())
            assertEquals(5L, second.totalItems)
        }
    }

    @Test
    fun priorityIsPartOfTheOrderAndAnExactlyFullLastPageHasNoToken() = runBlocking {
        withRepository { repository ->
            repository.upsert(event("low", occurredAt = 40, priority = 0))
            repository.upsert(event("high-old", occurredAt = 10, priority = 2))
            repository.upsert(event("high-new", occurredAt = 20, priority = 2))
            repository.upsert(event("mid", occurredAt = 30, priority = 1))

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val last = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("high-new", "high-old"), first.items.ids())
            assertEquals(listOf("mid", "low"), last.items.ids())
            assertNull(last.next, "two rows for a limit of two proves nothing about a third")
            assertFalse(last.hasMore)
            assertEquals(4L, last.totalItems)
        }
    }

    @Test
    fun equalPriorityAndTimestampKeepTheIdTieBreakAcrossPages() = runBlocking {
        withRepository { repository ->
            listOf("e1", "e2", "e3", "e4").forEach { id ->
                repository.upsert(event(id, occurredAt = 50, priority = 1))
            }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("e1", "e2"), first.items.ids())
            assertEquals(listOf("e3", "e4"), second.items.ids())
            assertEquals(4, (first.items + second.items).ids().distinct().size)
        }
    }

    @Test
    fun tokenFromAnotherFilterIsStaleAndNotReused() = runBlocking {
        withRepository { repository ->
            repository.upsert(event("e1", occurredAt = 10))
            repository.upsert(event("e2", occurredAt = 20).copy(readAt = Instant.fromEpochMilliseconds(30)))
            repository.upsert(event("e3", occurredAt = 30))

            val first = repository.keysetPage(PageAnchor.Start, limit = 1)
            val token = assertNotNull(first.next)
            val unreadOnly = InboxFilter(unreadOnly = true)

            val mismatch = repository.getInboxPage(
                filter = unreadOnly,
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    // The token was minted for the unfiltered inbox.
                    queryFingerprint = LocalPagingQueries.inbox(InboxFilter()),
                ),
            )

            assertIs<StalePageToken>(mismatch.exceptionOrNull())
        }
    }

    @Test
    fun mutedFilterIsPartOfTheQueryFingerprint() = runBlocking {
        withRepository { repository ->
            repository.upsert(event("e1", occurredAt = 10))
            repository.upsert(event("e2", occurredAt = 20))

            val first = repository.keysetPage(PageAnchor.Start, limit = 1)
            val token = assertNotNull(first.next)
            val includeMuted = InboxFilter(includeMuted = true)

            val mismatch = repository.getInboxPage(
                filter = includeMuted,
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    queryFingerprint = LocalPagingQueries.inbox(InboxFilter()),
                ),
            )

            assertIs<StalePageToken>(mismatch.exceptionOrNull())
        }
    }

    private suspend fun withRepository(
        block: suspend (InboxRepositoryImpl) -> Unit,
    ) = TestDb().use { db ->
        val repository = InboxRepositoryImpl(db.database)
        block(repository)
    }

    private fun after(page: Page<InboxEvent>): PageAnchor {
        val token = assertNotNull(page.next, "expected another page")
        assertTrue(page.hasMore)
        return PageAnchor.After(token)
    }

    private suspend fun InboxRepositoryImpl.keysetPage(
        anchor: PageAnchor,
        limit: Int,
        filter: InboxFilter = InboxFilter(),
    ): Page<InboxEvent> = getInboxPage(
        filter = filter,
        request = PageRequest(
            anchor = anchor,
            limit = limit,
            queryFingerprint = LocalPagingQueries.inbox(filter),
        ),
    ).getOrThrow()

    private fun List<InboxEvent>.ids(): List<String> = map(InboxEvent::id)

    private fun event(
        id: String,
        occurredAt: Long,
        priority: Int = 0,
    ) = InboxEvent(
        id = id,
        kind = InboxKind.REPLY,
        sourceId = "forum",
        title = "event $id",
        summary = "summary",
        reference = null,
        occurredAt = Instant.fromEpochMilliseconds(occurredAt),
        priority = priority,
    )
}
