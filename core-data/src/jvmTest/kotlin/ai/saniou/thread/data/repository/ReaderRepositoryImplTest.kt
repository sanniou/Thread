package ai.saniou.thread.data.repository

import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.data.parser.FeedParserFactory
import ai.saniou.thread.data.parser.HtmlParser
import ai.saniou.thread.data.parser.JsonParser
import ai.saniou.thread.data.parser.RssParser
import ai.saniou.thread.data.reader.ReaderSubscriptionCodec
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ReaderRepositoryImplTest {
    @Test
    fun feedSourceCrudValidatesInputAndPersistsSelectorConfig() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            val source = feedSource("feed", "https://example.test/rss")

            repository.addFeedSource(source)
            assertEquals(listOf(source), repository.getAllFeedSources().first())
            assertEquals(source, repository.getFeedSource("feed"))

            val updated = source.copy(name = "Renamed", refreshInterval = 120_000)
            repository.updateFeedSource(updated)
            assertEquals("Renamed", repository.getFeedSource("feed")?.name)
            assertEquals(120_000, repository.getFeedSource("feed")?.refreshInterval)

            repository.deleteFeedSource("feed")
            assertEquals(emptyList(), repository.getAllFeedSources().first())
            assertEquals(null, repository.getFeedSource("feed"))
        }
    }

    @Test
    fun feedSourceValidationRejectsBlankIdsNonHttpUrlsAndTooShortIntervals() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)

            assertFailsWith<IllegalArgumentException> {
                repository.addFeedSource(feedSource(" ", "https://example.test/rss"))
            }
            assertFailsWith<IllegalArgumentException> {
                repository.addFeedSource(feedSource("feed", "ftp://example.test/rss"))
            }
            assertFailsWith<IllegalArgumentException> {
                repository.addFeedSource(feedSource("feed", "https://example.test/rss").copy(refreshInterval = 1_000))
            }
            assertFailsWith<IllegalArgumentException> {
                repository.addFeedSource(
                    feedSource("feed", "https://example.test/rss").copy(
                        type = FeedType.JSON,
                        selectorConfig = emptyMap(),
                    )
                )
            }
            assertTrue(repository.getAllFeedSources().first().isEmpty())
        }
    }

    @Test
    fun markReadAndBookmarkedUpdateArticleStateCountsAndRecentList() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))
            insertArticle(db, "a1", "First", publishDate = 10)
            insertArticle(db, "a2", "Second", publishDate = 20)

            assertEquals(2 to 2, repository.getArticleCounts("feed").first())

            repository.markArticleAsRead("a1", true)
            repository.markArticleAsBookmarked("a1", true)
            repository.markArticleAsRead("missing", true)
            repository.markArticleAsBookmarked("missing", true)

            val article = assertNotNull(repository.getArticle("a1"))
            assertTrue(article.isRead)
            assertTrue(article.isBookmarked)
            assertEquals(2 to 1, repository.getArticleCounts("feed").first())

            val recent = repository.getRecentArticles(limit = 10, offset = 0)
            assertEquals(listOf("a2", "a1"), recent.map { it.article.id })
            assertEquals("Feed", recent.first().sourceName)
        }
    }

    @Test
    fun refreshFeedParsesRssCachesArticlesCreatesInboxEventsAndThrottles() = runBlocking {
        TestDb().use { db ->
            var requests = 0
            val http = HttpClient(
                MockEngine {
                    requests += 1
                    respond(
                        content = RSS,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/rss+xml"),
                    )
                }
            )
            val repository = repository(db, http)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))

            assertTrue(repository.refreshFeed("feed").isSuccess)
            assertEquals(1, requests)
            assertEquals(2 to 2, repository.getArticleCounts("feed").first())
            val article = assertNotNull(repository.getArticle("https://example.test/1"))
            assertEquals("One", article.title)
            assertNotNull(db.database.inboxEventQueries.getInboxEvent("reader:feed:https://example.test/1").executeAsOneOrNull())
            assertTrue(db.database.feedSourceQueries.getFeedSourceById("feed").executeAsOne().lastUpdate > 0)

            assertTrue(repository.refreshFeed("feed", forceRefresh = false).isSuccess)
            assertEquals(1, requests, "fresh feed must not hit the network again")

            assertTrue(repository.refreshFeed("feed", forceRefresh = true).isSuccess)
            assertEquals(2, requests)
        }
    }

    @Test
    fun refreshFeedSurfacesHttpAndEmptyFeedFailuresWithoutCaching() = runBlocking {
        TestDb().use { db ->
            var response: Pair<HttpStatusCode, String> = HttpStatusCode.OK to "<rss><channel></channel></rss>"
            val http = HttpClient(MockEngine { respond(response.second, response.first) })
            val repository = repository(db, http)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))

            val empty = repository.refreshFeed("feed")
            assertEquals("Invalid or empty RSS/Atom document", empty.exceptionOrNull()?.message)
            assertEquals(0 to 0, repository.getArticleCounts("feed").first())

            response = HttpStatusCode.InternalServerError to "oops"
            val failed = repository.refreshFeed("feed", forceRefresh = true)
            assertTrue(failed.exceptionOrNull()?.message.orEmpty().contains("Feed request failed: 500"))

            val missing = repository.refreshFeed("missing")
            assertTrue(missing.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun filteredPagingAppliesSourceReadBookmarkAndSearchWithExactTotals() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))
            repository.addFeedSource(feedSource("other", "https://other.example/rss"))
            insertArticle(db, "a1", "Kotlin 排版", publishDate = 10, isBookmarked = 1)
            insertArticle(db, "a2", "Rust 所有权", publishDate = 20, isRead = 1)
            insertArticle(db, "a3", "Kotlin 协程", publishDate = 20, sourceId = "other")
            insertArticle(db, "a4", "设计系统", publishDate = 40, sourceId = "other")

            val all = repository.getArticlesPage(limit = 10, offset = 0)
            assertEquals(4, all.totalCount)
            // publishDate DESC with the id tiebreaker keeps a2 before a3.
            assertEquals(listOf("a4", "a2", "a3", "a1"), all.items.map { it.article.id })
            assertEquals("Feed", all.items.first { it.article.id == "a1" }.sourceName)

            val scoped = repository.getArticlesPage(
                feedSourceId = "feed",
                limit = 10,
                offset = 0,
            )
            assertEquals(2, scoped.totalCount)
            assertEquals(listOf("a2", "a1"), scoped.items.map { it.article.id })

            val unread = repository.getArticlesPage(
                isRead = false,
                limit = 10,
                offset = 0,
            )
            assertEquals(3, unread.totalCount)
            assertEquals(listOf("a4", "a3", "a1"), unread.items.map { it.article.id })

            val bookmarked = repository.getArticlesPage(
                isBookmarked = true,
                limit = 10,
                offset = 0,
            )
            assertEquals(1, bookmarked.totalCount)
            assertEquals(listOf("a1"), bookmarked.items.map { it.article.id })

            val searched = repository.getArticlesPage(
                query = "Kotlin",
                limit = 10,
                offset = 0,
            )
            assertEquals(2, searched.totalCount)
            assertEquals(listOf("a3", "a1"), searched.items.map { it.article.id })

            val combined = repository.getArticlesPage(
                feedSourceId = "feed",
                query = "Kotlin",
                isRead = false,
                limit = 10,
                offset = 0,
            )
            assertEquals(1, combined.totalCount)
            assertEquals(listOf("a1"), combined.items.map { it.article.id })
        }
    }

    @Test
    fun filteredPagingHasNoDuplicateRowsAcrossOffsets() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))
            (1..7).forEach { index ->
                insertArticle(
                    db = db,
                    id = "a$index",
                    title = "文章 $index",
                    publishDate = index.toLong(),
                )
            }

            val first = repository.getArticlesPage(limit = 3, offset = 0)
            val second = repository.getArticlesPage(limit = 3, offset = 3)
            val third = repository.getArticlesPage(limit = 3, offset = 6)

            assertEquals(7, first.totalCount)
            assertEquals(listOf("a7", "a6", "a5"), first.items.map { it.article.id })
            assertEquals(listOf("a4", "a3", "a2"), second.items.map { it.article.id })
            assertEquals(listOf("a1"), third.items.map { it.article.id })
            val ids = (first.items + second.items + third.items).map { it.article.id }
            assertEquals(7, ids.distinct().size)
        }
    }

    @Test
    fun filteredPagingRejectsInvalidArgumentsAndCountsMatchThePagingScope() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))
            insertArticle(db, "a1", "Kotlin 排版", publishDate = 10, isBookmarked = 1)
            insertArticle(db, "a2", "Rust 所有权", publishDate = 20, isRead = 1)

            assertFailsWith<IllegalArgumentException> {
                repository.getArticlesPage(limit = 0, offset = 0)
            }
            assertFailsWith<IllegalArgumentException> {
                repository.getArticlesPage(limit = 10, offset = -1)
            }

            val all = repository.getArticleFilterCounts()
            assertEquals(2, all.all)
            assertEquals(1, all.unread)
            assertEquals(1, all.bookmarked)

            val scoped = repository.getArticleFilterCounts(feedSourceId = "feed", query = "Kotlin")
            assertEquals(1, scoped.all)
            assertEquals(1, scoped.unread)
            assertEquals(1, scoped.bookmarked)
        }
    }

    @Test
    fun subscriptionExportImportAddsSkipsAndUpdatesSources() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addFeedSource(feedSource("feed", "https://example.test/rss"))

            val payload = repository.exportSubscriptions(ReaderSubscriptionFormat.JSON).getOrThrow()
            assertTrue(payload.contains("thread-reader-subscriptions"))

            val imported = repository.importSubscriptions(payload, ReaderSubscriptionFormat.JSON).getOrThrow()
            assertEquals(0, imported.added)
            assertEquals(0, imported.updated)
            assertEquals(1, imported.skipped)

            val fresh = repository.importSubscriptions(
                payload.replace("https://example.test/rss", "https://example.test/new"),
                ReaderSubscriptionFormat.JSON,
            ).getOrThrow()
            assertEquals(0, fresh.added)
            assertEquals(1, fresh.updated)
            assertEquals("https://example.test/new", repository.getFeedSource("feed")?.url)
        }
    }

    private fun repository(
        db: TestDb,
        http: HttpClient = HttpClient(MockEngine { respond("") }),
    ) = ReaderRepositoryImpl(
        db = db.database,
        parserFactory = FeedParserFactory(RssParser(), JsonParser(), HtmlParser()),
        httpClient = http,
        refreshCoordinator = ImmediateRefreshCoordinator(),
        freshnessStore = CacheFreshnessStore(db.database),
        cachePolicyProvider = DefaultCachePolicyProvider(),
        subscriptionCodec = ReaderSubscriptionCodec(),
    )

    private fun feedSource(id: String, url: String) = FeedSource(
        id = id,
        name = "Feed",
        url = url,
        type = FeedType.RSS,
        refreshInterval = 60_000,
    )

    private suspend fun insertArticle(
        db: TestDb,
        id: String,
        title: String,
        publishDate: Long,
        sourceId: String = "feed",
        isRead: Long = 0,
        isBookmarked: Long = 0,
    ) {
        db.database.articleQueries.insertArticle(
            id = id,
            feedSourceId = sourceId,
            title = title,
            description = "description",
            content = "content",
            link = "https://example.test/$id",
            author = "author",
            publishDate = publishDate,
            isRead = isRead,
            isBookmarked = isBookmarked,
            imageUrl = null,
            rawContent = null,
        )
    }

    private companion object {
        val RSS = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>Example</title>
                <item>
                  <title>One</title>
                  <link>https://example.test/1</link>
                  <description><![CDATA[<p>Hello <b>one</b></p>]]></description>
                  <pubDate>Wed, 02 Oct 2002 13:00:00 GMT</pubDate>
                </item>
                <item>
                  <title>Two</title>
                  <link>https://example.test/2</link>
                  <description>Hello two</description>
                  <pubDate>Thu, 03 Oct 2002 13:00:00 GMT</pubDate>
                </item>
              </channel>
            </rss>
        """.trimIndent()
    }
}
