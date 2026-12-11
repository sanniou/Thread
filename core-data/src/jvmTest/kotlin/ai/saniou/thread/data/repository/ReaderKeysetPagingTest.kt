package ai.saniou.thread.data.repository

import ai.saniou.thread.data.parser.FeedParserFactory
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.data.reader.ReaderSubscriptionCodec
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Keyset paging of the Reader over a real in-memory SQLite database.
 *
 * The order is `publishDate DESC, id ASC` (the same order the legacy offset page
 * uses); the cursor is that order's last-row position. A refresh that inserts or
 * removes an article between two reads must not shift the next page.
 */
class ReaderKeysetPagingTest {

    @Test
    fun threePageWalkHasNoDuplicateOrSkippedId() = runBlocking {
        withRepository { db, repository ->
            (1..6).forEach { index -> insertArticle(db, "a$index", publishDate = index * 10L) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val second = repository.keysetPage(after(first), limit = 2)
            val third = repository.keysetPage(after(second), limit = 2)

            assertEquals(listOf("a6", "a5"), first.items.ids())
            assertEquals(listOf("a4", "a3"), second.items.ids())
            assertEquals(listOf("a2", "a1"), third.items.ids())
            assertEquals(
                listOf("a6", "a5", "a4", "a3", "a2", "a1"),
                (first.items + second.items + third.items).ids(),
            )
            assertEquals("Feed", first.items.first().sourceName)
            assertNull(third.next)
        }
    }

    @Test
    fun insertingANewerArticleBetweenPagesDoesNotShiftTheNextPage() = runBlocking {
        withRepository { db, repository ->
            (1..6).forEach { index -> insertArticle(db, "a$index", publishDate = index * 10L) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            // A feed refresh inserts a newer article: an offset read would re-read a5.
            insertArticle(db, "fresh", publishDate = 100)

            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("a4", "a3"), second.items.ids())
            assertEquals(7L, second.totalItems)
        }
    }

    @Test
    fun deletingARowFromTheFirstPageDoesNotSkipASurvivingRow() = runBlocking {
        withRepository { db, repository ->
            (1..6).forEach { index -> insertArticle(db, "a$index", publishDate = index * 10L) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            db.execute("DELETE FROM ArticleEntity WHERE id = 'a6'")

            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("a4", "a3"), second.items.ids())
            assertEquals(5L, second.totalItems)
        }
    }

    @Test
    fun exactlyFullLastPageHasNoNextToken() = runBlocking {
        withRepository { db, repository ->
            (1..4).forEach { index -> insertArticle(db, "a$index", publishDate = index * 10L) }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val last = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("a2", "a1"), last.items.ids())
            assertNull(last.next, "two rows for a limit of two proves nothing about a third")
            assertFalse(last.hasMore)
            assertEquals(4L, last.totalItems)
        }
    }

    @Test
    fun equalPublishDateKeepsTheIdTieBreakAcrossPages() = runBlocking {
        withRepository { db, repository ->
            listOf("a1", "a2", "a3", "a4").forEach { id ->
                insertArticle(db, id, publishDate = 50)
            }

            val first = repository.keysetPage(PageAnchor.Start, limit = 2)
            val second = repository.keysetPage(after(first), limit = 2)

            assertEquals(listOf("a1", "a2"), first.items.ids())
            assertEquals(listOf("a3", "a4"), second.items.ids())
            assertEquals(4, (first.items + second.items).ids().distinct().size)
        }
    }

    @Test
    fun tokenFromAnotherSourceOrFilterIsStale() = runBlocking {
        withRepository { db, repository ->
            insertArticle(db, "a1", publishDate = 10)
            insertArticle(db, "a2", publishDate = 20)

            val first = repository.keysetPage(PageAnchor.Start, limit = 1)
            val token = assertNotNull(first.next)

            val otherSource = repository.getArticlesPage(
                feedSourceId = "feed",
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    // The token was minted for "all sources".
                    queryFingerprint = LocalPagingQueries.reader(null, "", null, null),
                ),
            )
            val otherFilter = repository.getArticlesPage(
                isBookmarked = true,
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    queryFingerprint = LocalPagingQueries.reader(null, "", null, null),
                ),
            )

            assertIs<StalePageToken>(otherSource.exceptionOrNull())
            assertIs<StalePageToken>(otherFilter.exceptionOrNull())
        }
    }

    @Test
    fun totalItemsMatchesTheFilterCountOnEveryPage() = runBlocking {
        withRepository { db, repository ->
            (1..5).forEach { index -> insertArticle(db, "a$index", publishDate = index * 10L) }

            val first = repository.getArticlesPage(
                request = PageRequest(
                    anchor = PageAnchor.Start,
                    limit = 3,
                    queryFingerprint = LocalPagingQueries.reader(null, "", null, null),
                ),
            ).getOrThrow()
            val second = repository.getArticlesPage(
                request = PageRequest(
                    anchor = PageAnchor.After(assertNotNull(first.next)),
                    limit = 3,
                    queryFingerprint = LocalPagingQueries.reader(null, "", null, null),
                ),
            ).getOrThrow()

            assertEquals(5L, first.totalItems)
            assertEquals(5L, second.totalItems)
            assertEquals(3, first.items.size)
            assertEquals(2, second.items.size)
        }
    }

    private suspend fun withRepository(
        block: suspend (TestDb, ReaderRepositoryImpl) -> Unit,
    ) = TestDb().use { db ->
        val repository = ReaderRepositoryImpl(
            db = db.database,
            parserFactory = FeedParserFactory(
                ai.saniou.thread.data.parser.RssParser(),
                ai.saniou.thread.data.parser.JsonParser(),
                ai.saniou.thread.data.parser.HtmlParser(),
            ),
            httpClient = HttpClient(MockEngine { respond("") }),
            refreshCoordinator = ImmediateRefreshCoordinator(),
            freshnessStore = CacheFreshnessStore(db.database),
            cachePolicyProvider = DefaultCachePolicyProvider(),
            subscriptionCodec = ReaderSubscriptionCodec(),
        )
        repository.addFeedSource(
            FeedSource(
                id = "feed",
                name = "Feed",
                url = "https://example.test/rss",
                type = FeedType.RSS,
                refreshInterval = 60_000,
            ),
        )
        block(db, repository)
    }

    private fun after(page: Page<ArticleWithSource>): PageAnchor {
        val token = assertNotNull(page.next, "expected another page")
        assertTrue(page.hasMore)
        return PageAnchor.After(token)
    }

    private suspend fun ReaderRepositoryImpl.keysetPage(
        anchor: PageAnchor,
        limit: Int,
    ): Page<ArticleWithSource> = getArticlesPage(
        request = PageRequest(
            anchor = anchor,
            limit = limit,
            queryFingerprint = LocalPagingQueries.reader(null, "", null, null),
        ),
    ).getOrThrow()

    private fun List<ArticleWithSource>.ids(): List<String> = map { it.article.id }

    private suspend fun insertArticle(db: TestDb, id: String, publishDate: Long) {
        db.database.articleQueries.insertArticle(
            id = id,
            feedSourceId = "feed",
            title = "title $id",
            description = "description",
            content = "content",
            link = "https://example.test/$id",
            author = "author",
            publishDate = publishDate,
            isRead = 0,
            isBookmarked = 0,
            imageUrl = null,
            rawContent = null,
        )
    }
}
