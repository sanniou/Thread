package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.data.source.tieba.TiebaThreadStoreSync
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.model.bookmark.Bookmark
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
 * Keyset paging of the Library over a real in-memory SQLite database.
 *
 * The sibling [BookmarkRepositoryImplTest] covers the legacy offset page; this
 * file only asserts the v2 keyset contract: a page walk never repeats or skips a
 * row even when the rows change between reads, and a token is only handed out
 * when the SQL proved another row exists.
 */
class BookmarkKeysetPagingTest {

    @Test
    fun threePageWalkHasNoDuplicateOrSkippedId() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            (1..6).forEach { index -> repository.addBookmark(bookmark("b$index", at = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val second = repository.keysetPage(after(first), limit = 2)
            val third = repository.keysetPage(after(second), limit = 2)

            assertEquals(listOf("b6", "b5"), first.items.ids())
            assertEquals(listOf("b4", "b3"), second.items.ids())
            assertEquals(listOf("b2", "b1"), third.items.ids())
            assertEquals(
                listOf("b6", "b5", "b4", "b3", "b2", "b1"),
                (first.items + second.items + third.items).ids(),
            )
            assertNull(third.next, "the walk ended, so the last page has no token")
        }
    }

    @Test
    fun insertingANewerRowBetweenPagesDoesNotShiftTheNextPage() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            (1..6).forEach { index -> repository.addBookmark(bookmark("b$index", at = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            // A new bookmark is newer than every loaded row: an offset page would
            // now re-read b5. The keyset continues strictly after b5's position.
            repository.addBookmark(bookmark("new", at = 100))

            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("b4", "b3"), second.items.ids())
            assertEquals(2, second.items.size)
            assertEquals(second.items.size, second.items.ids().distinct().size)
            assertEquals(7L, second.totalItems)
        }
    }

    @Test
    fun deletingARowFromTheFirstPageDoesNotSkipASurvivingRow() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            (1..6).forEach { index -> repository.addBookmark(bookmark("b$index", at = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            assertEquals(listOf("b6", "b5"), first.items.ids())
            repository.removeBookmark("b6")

            // With offsets this read would start after b5 and skip b4.
            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("b4", "b3"), second.items.ids())
            assertNull(
                second.items.map(Bookmark::id).firstOrNull { it == "b6" },
                "the deleted row must not reappear",
            )
            assertEquals(5L, second.totalItems)
        }
    }

    @Test
    fun exactlyFullLastPageHasNoNextToken() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            (1..4).forEach { index -> repository.addBookmark(bookmark("b$index", at = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val last = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("b2", "b1"), last.items.ids())
            assertNull(last.next, "two rows for a limit of two proves nothing about a third")
            assertFalse(last.hasMore)
            assertEquals(4L, last.totalItems)
        }
    }

    @Test
    fun equalTimestampsKeepTheIdTieBreakAcrossPages() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            listOf("b1", "b2", "b3", "b4").forEach { id ->
                repository.addBookmark(bookmark(id, at = 50))
            }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("b1", "b2"), first.items.ids())
            assertEquals(listOf("b3", "b4"), second.items.ids())
            assertEquals(4, (first.items + second.items).ids().distinct().size)
        }
    }

    @Test
    fun totalItemsIsTheCountQueryForEveryPage() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            (1..5).forEach { index -> repository.addBookmark(bookmark("b$index", at = index * 10L)) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 3)
            val second = repository.keysetPage(after(first), limit = 3)

            assertEquals(5L, first.totalItems)
            assertEquals(5L, second.totalItems)
            assertEquals(3, first.items.size)
            assertEquals(2, second.items.size)
        }
    }

    @Test
    fun tokenFromAnotherFilterIsStaleAndNotReused() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("text", at = 30))
            repository.addBookmark(bookmark("link", at = 20).asLink())

            val first = repository.keysetPage(PageAnchor.Start, limit = 1)
            val token = assertNotNull(first.next)

            val mismatch = repository.getBookmarksPage(
                type = "LINK",
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    // The caller's fingerprint names the previous, unfiltered query.
                    queryFingerprint = LocalPagingQueries.library(null, null, null),
                ),
            )

            assertIs<StalePageToken>(mismatch.exceptionOrNull())
            Unit
        }
    }

    private fun after(page: Page<Bookmark>): PageAnchor {
        val token = assertNotNull(page.next, "expected another page")
        assertTrue(page.hasMore)
        return PageAnchor.After(token)
    }

    private suspend fun BookmarkRepositoryImpl.keysetPage(
        anchor: PageAnchor,
        limit: Int,
    ): Page<Bookmark> = getBookmarksPage(
        request = PageRequest(
            anchor = anchor,
            limit = limit,
            queryFingerprint = LocalPagingQueries.library(null, null, null),
        ),
    ).getOrThrow()

    private fun List<Bookmark>.ids(): List<String> = map(Bookmark::id)

    private fun repository(db: TestDb): BookmarkRepositoryImpl {
        val threadStore = TiebaThreadStoreSync(
            api = unimplementedProxy<OfficialTiebaApi>(),
            webApi = unimplementedProxy<WebTiebaApi>(),
            parameterProvider = TiebaParameterProvider(NoopAccountRepository()),
        )
        return BookmarkRepositoryImpl(db.database, threadStore)
    }

    private fun bookmark(id: String, at: Long) = Bookmark.Text(
        id = id,
        createdAt = Instant.fromEpochMilliseconds(at),
        tags = emptyList(),
        content = "note $id",
    )

    private fun Bookmark.asLink() = Bookmark.Link(
        id = id,
        createdAt = createdAt,
        tags = emptyList(),
        url = "https://example.test/$id",
        title = "link $id",
        description = null,
        favicon = null,
    )
}
