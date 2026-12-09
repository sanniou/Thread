package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.reader.Article as DomainArticle
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.article.ArticleBlockKind
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Adapter mapping with a fake repository: domain -> presentation blocks, related
 * exclusion/de-duplication and the write/callback ports.
 */
class DomainArticleDependenciesTest {

    private val now = 10_000_000L

    @Test
    fun loadMapsArticleToPresentationBlocksAndMeta() = runTest {
        val article = testArticle(
            id = "a1",
            title = "Slow reading",
            content = "<h2>Section</h2><p>Body &amp; more</p>",
            description = "summary",
            author = "Ada",
            publishDateMs = now - 2 * 60 * 60 * 1000,
            imageUrl = "https://example.test/hero.png",
            isRead = false,
            isBookmarked = true,
        )
        val repository = FakeReaderRepository(
            articles = mapOf("a1" to article),
            sourceNames = mapOf("feed" to "订阅"),
        )
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            nowMs = { now },
        )

        val mapped = dependencies.load("a1").getOrThrow()

        assertEquals("a1", mapped.id)
        assertEquals("feed", mapped.sourceId)
        assertEquals("订阅", mapped.sourceName)
        assertEquals("Slow reading", mapped.title)
        assertEquals("Ada", mapped.author)
        assertEquals("2 小时前", mapped.publishedLabel)
        assertTrue(mapped.readingMinutes >= 1)
        assertEquals("https://example.test/hero.png", mapped.imageUrl)
        assertEquals(ThreadSource.Feed, mapped.accent)
        assertTrue(mapped.bookmarked)
        assertTrue(!mapped.read)
        assertEquals(
            listOf(ArticleBlockKind.Heading, ArticleBlockKind.Paragraph),
            mapped.blocks.map { it.kind },
        )
        assertEquals(listOf("Section", "Body & more"), mapped.blocks.map { it.text })
    }

    @Test
    fun loadFallsBackToTheSourceIdWhenTheFeedSourceReadFails() = runTest {
        val repository = FakeReaderRepository(
            articles = mapOf("a1" to testArticle(id = "a1", content = "<p>body</p>")),
            sourceFailure = IllegalStateException("source table down"),
        )
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            nowMs = { now },
        )

        val mapped = dependencies.load("a1").getOrThrow()

        assertEquals("feed", mapped.sourceName)
    }

    @Test
    fun loadFallsBackToRawContentWhenTheCleanedBodyIsBlank() = runTest {
        val article = testArticle(id = "a1", content = "", rawContent = "<p>raw body</p>")
        val repository = FakeReaderRepository(articles = mapOf("a1" to article))
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            nowMs = { now },
        )

        val mapped = dependencies.load("a1").getOrThrow()

        assertEquals(listOf("raw body"), mapped.blocks.map { it.text })
    }

    @Test
    fun aMissingArticleIsAFailureNotAnEmptyPage() = runTest {
        val dependencies = DomainArticleDependencies(
            readerRepository = FakeReaderRepository(articles = emptyMap()),
            nowMs = { now },
        )

        val result = dependencies.load("missing")

        assertTrue(result.isFailure)
    }

    @Test
    fun relatedExcludesTheCurrentArticleDeduplicatesAndAppliesTheLimit() = runTest {
        val repository = FakeReaderRepository(
            articles = emptyMap(),
            recent = listOf(
                recent("a1", "Current"),
                recent("a2", "Second"),
                recent("a2", "Second duplicate"),
                recent("a3", "Third"),
                recent("a4", "Fourth"),
            ),
        )
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            nowMs = { now },
        )

        val related = dependencies.related("a1", limit = 2)

        assertEquals(listOf("a2", "a3"), related.map { it.id })
        assertEquals(listOf("订阅 · 2 小时前", "订阅 · 2 小时前"), related.map { it.meta })
        assertEquals(6L to 0L, repository.recentRequests.single())
    }

    @Test
    fun relatedDegradesToEmptyWhenTheRepositoryThrows() = runTest {
        val repository = FakeReaderRepository(
            articles = emptyMap(),
            recentFailure = IllegalStateException("recent read failed"),
        )
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            nowMs = { now },
        )

        assertEquals(emptyList(), dependencies.related("a1", limit = 5))
    }

    @Test
    fun relatedWithANonPositiveLimitReadsNothing() = runTest {
        val repository = FakeReaderRepository(articles = emptyMap(), recent = listOf(recent("a2", "x")))
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            nowMs = { now },
        )

        assertEquals(emptyList(), dependencies.related("a1", limit = 0))
        assertEquals(emptyList(), repository.recentRequests)
    }

    @Test
    fun writesAndCallbacksForwardToTheRepository() = runTest {
        val repository = FakeReaderRepository(
            articles = mapOf("a1" to testArticle(id = "a1")),
        )
        val opened = mutableListOf<String>()
        val shared = mutableListOf<Pair<String, String>>()
        val copied = mutableListOf<String>()
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            onOpenOriginal = { opened += it },
            onShare = { title, link -> shared += title to link },
            onCopy = { copied += it },
            nowMs = { now },
        )

        assertTrue(dependencies.setBookmarked("a1", true).isSuccess)
        assertTrue(dependencies.setRead("a1", false).isSuccess)
        dependencies.openOriginal("https://example.test/a1")
        dependencies.openOriginal("   ")
        dependencies.share("Title", "https://example.test/a1")
        dependencies.copyLink("https://example.test/a1")
        dependencies.copyLink("")

        assertEquals(listOf("a1" to true), repository.bookmarkCalls)
        assertEquals(listOf("a1" to false), repository.readCalls)
        assertEquals(listOf("https://example.test/a1"), opened)
        assertEquals(listOf("Title" to "https://example.test/a1"), shared)
        assertEquals(listOf("https://example.test/a1"), copied)
    }

    @Test
    fun bookmarkedWriteGoesThroughTheInjectedTwoSurfacePort() = runTest {
        val repository = FakeReaderRepository(articles = mapOf("a2" to testArticle(id = "a2")))
        val calls = mutableListOf<Pair<String, Boolean>>()
        val dependencies = DomainArticleDependencies(
            readerRepository = repository,
            setArticleBookmarked = { articleId, bookmarked ->
                calls += articleId to bookmarked
            },
            nowMs = { now },
        )

        dependencies.setBookmarked("a2", true).getOrThrow()
        dependencies.setBookmarked("a2", false).getOrThrow()

        assertEquals(listOf("a2" to true, "a2" to false), calls)
        // The host owns the Reader + Library write; the adapter must not also
        // write the reader flag directly, or the two surfaces could diverge.
        assertTrue(repository.bookmarkCalls.isEmpty())
    }

    @Test
    fun readingMinutesIsAtLeastOneAndGrowsWithText() {
        assertEquals(1, readingMinutes(emptyList()))
        assertEquals(1, readingMinutes(listOf("short")))
        assertEquals(5, readingMinutes(listOf("中".repeat(2_000))))
    }

    private fun testArticle(
        id: String = "a1",
        title: String = "Article",
        content: String = "<p>Body</p>",
        rawContent: String? = null,
        description: String = "Summary",
        author: String? = "Ada",
        publishDateMs: Long = now - 2 * 60 * 60 * 1000,
        imageUrl: String? = null,
        isRead: Boolean = false,
        isBookmarked: Boolean = false,
    ): DomainArticle = DomainArticle(
        id = id,
        feedSourceId = "feed",
        title = title,
        description = description,
        content = content,
        link = "https://example.test/articles/$id",
        author = author,
        publishDate = Instant.fromEpochMilliseconds(publishDateMs),
        isRead = isRead,
        isBookmarked = isBookmarked,
        imageUrl = imageUrl,
        rawContent = rawContent,
    )

    private fun recent(id: String, title: String): ArticleWithSource = ArticleWithSource(
        article = testArticle(id = id, title = title),
        sourceName = "订阅",
        sourceIconUrl = null,
    )
}

private class FakeReaderRepository(
    private val articles: Map<String, DomainArticle>,
    private val recent: List<ArticleWithSource> = emptyList(),
    private val sourceNames: Map<String, String> = emptyMap(),
    private val sourceFailure: Throwable? = null,
    private val recentFailure: Throwable? = null,
) : ReaderRepository {
    val readCalls = mutableListOf<Pair<String, Boolean>>()
    val bookmarkCalls = mutableListOf<Pair<String, Boolean>>()
    val recentRequests = mutableListOf<Pair<Long, Long>>()

    override fun getAllFeedSources(): Flow<List<FeedSource>> = flowOf(emptyList())

    override suspend fun getFeedSource(id: String): FeedSource? {
        sourceFailure?.let { throw it }
        val name = sourceNames[id] ?: return null
        return FeedSource(id = id, name = name, url = "https://example.test/$id.rss", type = FeedType.RSS)
    }

    override suspend fun addFeedSource(feedSource: FeedSource) = Unit

    override suspend fun updateFeedSource(feedSource: FeedSource) = Unit

    override suspend fun deleteFeedSource(id: String) = Unit

    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<DomainArticle>> = flowOf(PagingData.empty())

    override suspend fun getArticle(id: String): DomainArticle? = articles[id]

    override suspend fun markArticleAsRead(id: String, isRead: Boolean) {
        readCalls += id to isRead
    }

    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) {
        bookmarkCalls += id to isBookmarked
    }

    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> = flowOf(0 to 0)

    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> {
        recentRequests += limit to offset
        recentFailure?.let { throw it }
        return recent.drop(offset.toInt()).take(limit.toInt())
    }

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage = ArticlePage(emptyList(), 0)

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.paging.Page<ArticleWithSource>> =
        error("this fake only exercises the recent-article window")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = ArticleFilterCounts()

    override suspend fun refreshAllFeeds(): ReaderRefreshReport = ReaderRefreshReport()

    override suspend fun refreshFeed(
        feedSourceId: String,
        forceRefresh: Boolean,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> =
        Result.success("")

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> = Result.success(ReaderImportReport())
}
