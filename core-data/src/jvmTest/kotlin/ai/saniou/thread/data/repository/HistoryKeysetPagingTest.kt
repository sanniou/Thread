package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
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

/**
 * Keyset paging of the v2 History surface over a real in-memory SQLite database.
 *
 * Same shape as [BookmarkKeysetPagingTest]: the point is that a walk over
 * `accessTime DESC, id ASC` never repeats or skips a surviving row even when rows
 * are inserted or deleted between two reads, and that `next` only exists when the
 * extra-row read proved it.
 */
class HistoryKeysetPagingTest {

    @Test
    fun threePageWalkHasNoDuplicateOrSkippedRow() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..6).forEach { index -> db.topic(index.toString()) }
            (1..6).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val second = repository.page(after(first), limit = 2)
            val third = repository.page(after(second), limit = 2)

            assertEquals(listOf("6", "5"), first.items.topicIds())
            assertEquals(listOf("4", "3"), second.items.topicIds())
            assertEquals(listOf("2", "1"), third.items.topicIds())
            assertEquals(
                listOf("6", "5", "4", "3", "2", "1"),
                (first.items + second.items + third.items).topicIds(),
            )
            assertNull(third.next, "the walk ended, so the last page has no token")
        }
    }

    @Test
    fun insertingANewerRowBetweenPagesDoesNotShiftTheNextPage() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..6).forEach { index -> db.topic(index.toString()) }
            (1..6).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }

            val first = repository.page(PageAnchor.Start, limit = 2)
            // A newer read than every loaded row: an offset page would re-read 5.
            db.topic("new")
            db.database.historyQueries.insertHistory("post", "new", "nmb", 100L)

            val second = repository.page(after(first), limit = 2)

            assertEquals(listOf("4", "3"), second.items.topicIds())
            assertEquals(2, second.items.size)
            assertEquals(7L, second.totalItems)
        }
    }

    @Test
    fun deletingARowFromTheFirstPageDoesNotSkipASurvivingRow() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..6).forEach { index -> db.topic(index.toString()) }
            (1..6).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val removed = db.database.historyQueries.let { queries ->
                val row = queries.keysetAll(null, null, null, 1).executeAsOne()
                queries.deleteHistoryById(row.id)
                row.id
            }
            assertTrue(removed > 0)

            val second = repository.page(after(first), limit = 2)

            assertEquals(listOf("4", "3"), second.items.topicIds())
            assertEquals(5L, second.totalItems)
        }
    }

    @Test
    fun exactlyFullLastPageHasNoNextToken() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..4).forEach { index -> db.topic(index.toString()) }
            (1..4).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val last = repository.page(after(first), limit = 2)

            assertEquals(listOf("2", "1"), last.items.topicIds())
            assertNull(last.next, "two rows for a limit of two proves nothing about a third")
            assertFalse(last.hasMore)
            assertEquals(4L, last.totalItems)
        }
    }

    @Test
    fun equalAccessTimesKeepTheIdTieBreakAcrossPages() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..4).forEach { index -> db.topic(index.toString()) }
            (1..4).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", 50L)
            }

            val first = repository.page(PageAnchor.Start, limit = 2)
            val second = repository.page(after(first), limit = 2)

            // Equal accessTime falls back to the row id ascending, so the two pages
            // are disjoint and together cover every row.
            assertEquals(listOf("1", "2"), first.items.topicIds())
            assertEquals(listOf("3", "4"), second.items.topicIds())
            assertEquals(4, (first.items + second.items).topicIds().distinct().size)
        }
    }

    @Test
    fun totalItemsIsTheCountQueryForEveryPage() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..5).forEach { index -> db.topic(index.toString()) }
            (1..5).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }

            val first = repository.page(PageAnchor.Start, limit = 3)
            val second = repository.page(after(first), limit = 3)

            assertEquals(5L, first.totalItems)
            assertEquals(5L, second.totalItems)
            assertEquals(3, first.items.size)
            assertEquals(2, second.items.size)
        }
    }

    @Test
    fun typeFilterIsARealSqlPredicateAndTheCountFollowsIt() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..3).forEach { index -> db.topic(index.toString()) }
            (1..3).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }
            db.article("a1")
            db.database.historyQueries.insertHistory("article", "a1", "feed", 40L)

            val posts = repository.page(PageAnchor.Start, limit = 10, type = "post")
            val articles = repository.page(PageAnchor.Start, limit = 10, type = "article")

            assertEquals(listOf("3", "2", "1"), posts.items.topicIds())
            assertEquals(3L, posts.totalItems)
            assertEquals(1, articles.items.size)
            assertEquals(1L, articles.totalItems)
        }
    }

    @Test
    fun tokenFromAnotherFilterIsStaleAndNotReused() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..2).forEach { index -> db.topic(index.toString()) }
            (1..2).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }
            db.article("a1")
            db.database.historyQueries.insertHistory("article", "a1", "feed", 40L)

            val first = repository.page(PageAnchor.Start, limit = 1)
            val token = assertNotNull(first.next)

            val mismatch = repository.repository.getHistoryPage(
                typeFilter = "article",
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    // The token was minted for the unfiltered query.
                    queryFingerprint = LocalPagingQueries.history(null),
                ),
            )

            assertIs<StalePageToken>(mismatch.exceptionOrNull())
        }
    }

    @Test
    fun removeFromHistoryDeletesExactlyOneRow() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            (1..2).forEach { index -> db.topic(index.toString()) }
            (1..2).forEach { index ->
                db.database.historyQueries.insertHistory("post", index.toString(), "nmb", index * 10L)
            }

            val first = repository.page(PageAnchor.Start, limit = 10)
            val row = first.items.first()
            assertTrue(row.historyId > 0)

            repository.repository.removeFromHistory(row.historyId).getOrThrow()

            assertEquals(1L, db.database.historyQueries.countAllHistory().executeAsOne())
            assertEquals(
                1L,
                repository.page(PageAnchor.Start, limit = 10).totalItems,
            )
        }
    }

    @Test
    fun removeFromHistoryRejectsAFabricatedRowId() = unitTest {
        TestDb().use { db ->
            val repository = repository(db)
            assertTrue(repository.repository.removeFromHistory(0L).isFailure)
            assertTrue(repository.repository.removeFromHistory(-1L).isFailure)
        }
    }

    private fun after(page: Page<HistoryItem>): PageAnchor {
        val token = assertNotNull(page.next, "expected another page")
        assertTrue(page.hasMore)
        return PageAnchor.After(token)
    }

    private fun List<HistoryItem>.topicIds(): List<String> =
        map { (it as HistoryPost).post.id }

    private class Repositories(val repository: HistoryRepositoryImpl) {
        suspend fun page(
            anchor: PageAnchor,
            limit: Int,
            type: String? = null,
        ): Page<HistoryItem> = repository.getHistoryPage(
            typeFilter = type,
            request = PageRequest(
                anchor = anchor,
                limit = limit,
                queryFingerprint = LocalPagingQueries.history(type),
            ),
        ).getOrThrow()
    }

    private fun repository(db: TestDb): Repositories =
        Repositories(HistoryRepositoryImpl(db.database, TestSourceCatalog()))

    /** One cached topic row, so a history row's target resolves.
     *
     * `mapHistoryRow` skips a history row whose topic is gone; these tests are
     * about the keyset walk, so every row must have a real target.
     */
    private suspend fun TestDb.topic(id: String) {
        database.topicQueries.upsertTopic(
            ai.saniou.thread.db.table.forum.Topic(
                id = id,
                sourceId = "nmb",
                channelId = "4",
                commentCount = 0,
                authorId = "author",
                authorName = "Author",
                title = "Topic $id",
                content = "content",
                summary = "summary",
                agreeCount = 0,
                disagreeCount = 0,
                isCollected = false,
                createdAt = 1,
                lastReplyAt = 0,
                lastVisitedAt = null,
                lastViewedCommentId = null,
            ),
        )
    }

    private suspend fun TestDb.article(id: String) {
        database.articleQueries.insertArticle(
            id = id,
            feedSourceId = "feed",
            title = "Article $id",
            description = "description",
            content = "content",
            link = "https://reader.test/$id",
            author = null,
            publishDate = 1,
            isRead = 0,
            isBookmarked = 0,
            imageUrl = null,
            rawContent = null,
        )
    }
}

/**
 * Runs a suspending test body and always returns [Unit].
 *
 * JUnit4 requires a void test method, and `= runBlocking { … }` would infer the
 * block's own return type; this keeps every `@Test` a `Unit` function without a
 * trailing `Unit` statement.
 */
private fun unitTest(body: suspend () -> Unit): Unit = runBlocking { body() }
