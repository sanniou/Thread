package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.v2.reader.ReaderFeedTypeV2
import ai.saniou.thread.v2.reader.ReaderSourceDraftV2
import ai.saniou.thread.v2.reader.ReaderTransferFormatV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Mapping and delegation coverage for the production Reader adapter. */
class DomainReaderDependenciesV2Test {

    private val now = 1_700_000_000_000L

    @Test
    fun sourcesMapTypeRefreshLabelAndSelectorConfig() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.sources += FeedSource(
            id = "src-json",
            name = "JSON 源",
            url = "https://json.example/feed",
            type = FeedType.JSON,
            description = "描述",
            iconUrl = "https://json.example/icon.png",
            lastUpdate = now - 3_600_000,
            selectorConfig = mapOf("item" to ".item"),
        )
        val dependencies = dependencies(repository)

        var observed = emptyList<ai.saniou.thread.v2.reader.ReaderSourceV2>()
        dependencies.observeSources().collect { observed = it }
        val source = observed.single()
        assertEquals(ReaderFeedTypeV2.Json, source.type)
        assertEquals("1 小时前", source.lastUpdateLabel)
        assertEquals("json.example", source.urlHost)
        assertEquals(mapOf("item" to ".item"), source.selectorConfig)
    }

    @Test
    fun recentArticlesMapsARealPageAndKeepsTheOffset() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.recentRows = listOf(
            ArticleWithSource(
                article = Article(
                    id = "a1",
                    feedSourceId = "src-tech",
                    title = "排版实验",
                    description = "第一行\n第二行",
                    content = "",
                    link = "https://src-tech.example/a1",
                    publishDate = Instant.fromEpochMilliseconds(now - 2 * 3_600_000),
                    isRead = true,
                    isBookmarked = true,
                ),
                sourceName = "技术与生活",
                sourceIconUrl = null,
            ),
        )
        val dependencies = dependencies(repository)

        val page = dependencies.recentArticles(limit = 40, offset = 20).getOrThrow()

        assertEquals(40L, repository.recentLimit)
        assertEquals(20L, repository.recentOffset)
        assertFalse(page.hasMore)
        val item = page.items.single()
        assertEquals("技术与生活", item.sourceName)
        assertEquals("排版实验", item.title)
        assertEquals("第一行 第二行", item.excerpt)
        assertEquals("2 小时前", item.publishedLabel)
        assertTrue(item.read)
        assertTrue(item.bookmarked)
        assertEquals("https://src-tech.example/a1", item.link)
    }

    @Test
    fun aFullPageMeansMoreAndAnEmptyPageMeansTheEnd() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.recentRows = listOf(row("a1"), row("a2"))
        val dependencies = dependencies(repository)

        assertTrue(dependencies.recentArticles(2, 0).getOrThrow().hasMore)

        repository.recentRows = emptyList()
        assertFalse(dependencies.recentArticles(2, 2).getOrThrow().hasMore)
    }

    @Test
    fun blankTitleAndDescriptionAreHonestFallbacks() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.recentRows = listOf(row("a1", title = "", description = ""))
        val dependencies = dependencies(repository)

        val item = dependencies.recentArticles(1, 0).getOrThrow().items.single()
        assertEquals("无标题文章", item.title)
        assertEquals("", item.excerpt)
    }

    @Test
    fun invalidPageArgumentsFailInsteadOfReading() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository)

        assertTrue(dependencies.recentArticles(0, 0).isFailure)
        assertTrue(dependencies.recentArticles(10, -1).isFailure)
        assertNull(repository.recentLimit)
    }

    @Test
    fun addSourceBuildsARepositoryRowWithAGeneratedId() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository, generatedId = "generated-id")

        val result = dependencies.addSource(
            ReaderSourceDraftV2(
                name = "  新订阅 ",
                url = "  https://new.example/feed.xml ",
                type = ReaderFeedTypeV2.Rss,
                description = " ",
            ),
        ).getOrThrow()

        val added = repository.added.single()
        assertEquals("generated-id", added.id)
        assertEquals("新订阅", added.name)
        assertEquals("https://new.example/feed.xml", added.url)
        assertEquals(FeedType.RSS, added.type)
        assertNull(added.description)
        assertEquals(3_600_000L, added.refreshInterval)
        assertEquals("新订阅", result.name)
        assertEquals("generated-id", result.id)
    }

    @Test
    fun addingAJsonSourcePersistsItsSelectorMap() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository, generatedId = "generated-json")

        dependencies.addSource(
            ReaderSourceDraftV2(
                name = "JSON 源",
                url = "https://json.example/feed",
                type = ReaderFeedTypeV2.Json,
                selectorConfig = mapOf(
                    "itemsPath" to "$.items",
                    "titlePath" to "$.title",
                ),
            ),
        ).getOrThrow()

        val added = repository.added.single()
        assertEquals("generated-json", added.id)
        assertEquals(FeedType.JSON, added.type)
        assertEquals(
            mapOf("itemsPath" to "$.items", "titlePath" to "$.title"),
            added.selectorConfig,
        )
    }

    @Test
    fun addingAnHtmlSourcePersistsCssSelectors() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository, generatedId = "generated-html")

        dependencies.addSource(
            ReaderSourceDraftV2(
                name = "HTML 源",
                url = "https://html.example/list",
                type = ReaderFeedTypeV2.Html,
                selectorConfig = mapOf("item" to "article.card", "title" to "h2"),
            ),
        ).getOrThrow()

        val added = repository.added.single()
        assertEquals(FeedType.HTML, added.type)
        assertEquals(
            mapOf("item" to "article.card", "title" to "h2"),
            added.selectorConfig,
        )
    }

    @Test
    fun updatePreservesUntouchedRepositoryFieldsAndSelectorFallback() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.sources += FeedSource(
            id = "src-json",
            name = "旧名称",
            url = "https://old.example/feed",
            type = FeedType.JSON,
            description = "旧描述",
            iconUrl = "https://old.example/icon.png",
            lastUpdate = 42L,
            selectorConfig = mapOf("item" to ".item"),
            autoRefresh = false,
            refreshInterval = 600_000L,
        )
        val dependencies = dependencies(repository)

        dependencies.updateSource(
            ReaderSourceDraftV2(
                sourceId = "src-json",
                name = "新名称",
                url = "https://new.example/feed",
                type = ReaderFeedTypeV2.Json,
                description = "",
                selectorConfig = emptyMap(),
            ),
        ).getOrThrow()

        val updated = repository.updated.single()
        assertEquals("新名称", updated.name)
        assertEquals("https://new.example/feed", updated.url)
        assertNull(updated.description)
        assertEquals(42L, updated.lastUpdate)
        assertEquals("https://old.example/icon.png", updated.iconUrl)
        assertEquals(mapOf("item" to ".item"), updated.selectorConfig)
        assertFalse(updated.autoRefresh)
        assertEquals(600_000L, updated.refreshInterval)
    }

    @Test
    fun updateWithoutAnIdFails() = runTest {
        val dependencies = dependencies(FakeReaderDomainRepository())

        val result = dependencies.updateSource(
            ReaderSourceDraftV2(
                name = "名称",
                url = "https://new.example/feed",
                type = ReaderFeedTypeV2.Rss,
            ),
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun refreshAndDeleteDelegateAndMapTheirReports() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.refreshReport = ReaderRefreshReport(
            refreshedSourceIds = setOf("src-tech"),
            failures = mapOf("src-design" to "timeout"),
        )
        val dependencies = dependencies(repository)

        val report = dependencies.refreshAll().getOrThrow()
        assertEquals(setOf("src-tech"), report.refreshedSourceIds)
        assertEquals("timeout", report.failures["src-design"])

        repository.refreshResult = Result.failure(IllegalStateException("HTTP 503"))
        assertEquals("HTTP 503", dependencies.refreshSource("src-tech").exceptionOrNull()?.message)
        assertEquals(listOf("src-tech"), repository.refreshedIds)

        dependencies.deleteSource("src-tech").getOrThrow()
        assertEquals(listOf("src-tech"), repository.deletedIds)
    }

    @Test
    fun exportAndImportMapFormatsAndSummaries() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.exportPayload = "<opml/>"
        repository.importReport = ReaderImportReport(added = 2, updated = 1, skipped = 3)
        val dependencies = dependencies(repository)

        assertEquals(
            "<opml/>",
            dependencies.exportSubscriptions(ReaderTransferFormatV2.Opml).getOrThrow(),
        )
        assertEquals(ReaderSubscriptionFormat.OPML, repository.exportFormat)

        val summary = dependencies.importSubscriptions(
            payload = "<opml/>",
            format = ReaderTransferFormatV2.Json,
        ).getOrThrow()
        assertEquals(2, summary.added)
        assertEquals(1, summary.updated)
        assertEquals(3, summary.skipped)
        assertEquals(ReaderSubscriptionFormat.JSON, repository.importFormat)
        assertEquals("<opml/>", repository.importPayload)
    }

    @Test
    fun articleOpenShareAndCopyUseTheInjectedCallbacks() = runTest {
        val opened = mutableListOf<String>()
        val copied = mutableListOf<String>()
        val shared = mutableListOf<Pair<String, String>>()
        val dependencies = DomainReaderDependenciesV2(
            readerRepository = FakeReaderDomainRepository(),
            onOpenArticle = { opened += it },
            onShare = { title, link -> shared += title to link },
            onCopy = { copied += it },
            nowMs = { now },
        )

        dependencies.openArticle("a1")
        dependencies.copyArticleLink("https://src-tech.example/a1")
        dependencies.shareArticle("排版实验", "https://src-tech.example/a1")
        dependencies.copyText("<opml/>")

        assertEquals(listOf("a1"), opened)
        assertEquals(
            listOf("https://src-tech.example/a1", "<opml/>"),
            copied,
        )
        assertEquals(listOf("排版实验" to "https://src-tech.example/a1"), shared)
    }

    private fun dependencies(
        repository: ReaderRepository,
        generatedId: String = "generated",
    ): DomainReaderDependenciesV2 = DomainReaderDependenciesV2(
        readerRepository = repository,
        newSourceId = { generatedId },
        nowMs = { now },
    )

    private fun row(
        id: String,
        title: String = "标题 $id",
        description: String = "摘要 $id",
    ): ArticleWithSource = ArticleWithSource(
        article = Article(
            id = id,
            feedSourceId = "src-tech",
            title = title,
            description = description,
            content = "",
            link = "https://src-tech.example/$id",
            publishDate = Instant.fromEpochMilliseconds(now - 60_000),
        ),
        sourceName = "技术与生活",
        sourceIconUrl = null,
    )
}

private class FakeReaderDomainRepository : ReaderRepository {
    val sources = mutableListOf<FeedSource>()
    var recentRows: List<ArticleWithSource> = emptyList()
    var recentLimit: Long? = null
    var recentOffset: Long? = null
    var refreshReport: ReaderRefreshReport = ReaderRefreshReport()
    var refreshResult: Result<Unit> = Result.success(Unit)
    var refreshAllResult: Result<ReaderRefreshReport>? = null
    var exportPayload: String = ""
    var exportFormat: ReaderSubscriptionFormat? = null
    var importReport: ReaderImportReport = ReaderImportReport()
    var importFormat: ReaderSubscriptionFormat? = null
    var importPayload: String? = null
    val added = mutableListOf<FeedSource>()
    val updated = mutableListOf<FeedSource>()
    val refreshedIds = mutableListOf<String>()
    val deletedIds = mutableListOf<String>()

    override fun getAllFeedSources(): Flow<List<FeedSource>> = flowOf(sources.toList())

    override suspend fun getFeedSource(id: String): FeedSource? =
        sources.firstOrNull { it.id == id }

    override suspend fun addFeedSource(feedSource: FeedSource) {
        added += feedSource
        sources += feedSource
    }

    override suspend fun updateFeedSource(feedSource: FeedSource) {
        updated += feedSource
        sources.replaceAll { if (it.id == feedSource.id) feedSource else it }
    }

    override suspend fun deleteFeedSource(id: String) {
        deletedIds += id
        sources.removeAll { it.id == id }
    }

    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> = emptyFlow()

    override suspend fun getArticle(id: String): Article? = null

    override suspend fun markArticleAsRead(id: String, isRead: Boolean) = Unit

    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) = Unit

    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> = flowOf(0 to 0)

    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> {
        recentLimit = limit
        recentOffset = offset
        return recentRows
    }

    override suspend fun refreshAllFeeds(): ReaderRefreshReport =
        refreshAllResult?.getOrThrow() ?: refreshReport

    override suspend fun refreshFeed(
        feedSourceId: String,
        forceRefresh: Boolean,
    ): Result<Unit> {
        refreshedIds += feedSourceId
        return refreshResult
    }

    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> {
        exportFormat = format
        return Result.success(exportPayload)
    }

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> {
        importPayload = payload
        importFormat = format
        return Result.success(importReport)
    }
}
