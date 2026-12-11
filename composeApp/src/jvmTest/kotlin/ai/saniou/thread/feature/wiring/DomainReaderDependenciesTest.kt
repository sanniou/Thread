package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.reader.Article as DomainArticle
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.reader.ReaderArticleQuery
import ai.saniou.thread.feature.reader.ReaderFeedType
import ai.saniou.thread.feature.reader.ReaderFilterCounts
import ai.saniou.thread.feature.reader.ReaderFilter
import ai.saniou.thread.feature.reader.ReaderSourceDraft
import ai.saniou.thread.feature.reader.ReaderTransferFormat
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Mapping and delegation coverage for the production Reader adapter. */
class DomainReaderDependenciesTest {

    private val now = 1_700_000_000_000L

    @Test
    fun sourcesMapTypeRefreshLabelCountsAndSelectorConfig() = runTest {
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
            autoRefresh = false,
            refreshInterval = 600_000L,
        )
        repository.sourceCounts["src-json"] = 12 to 3
        val dependencies = dependencies(repository)

        val source = dependencies.observeSources().first().single()
        assertEquals(ReaderFeedType.Json, source.type)
        assertEquals("1 小时前", source.lastUpdateLabel)
        assertEquals("json.example", source.urlHost)
        assertEquals(mapOf("item" to ".item"), source.selectorConfig)
        assertFalse(source.autoRefresh)
        assertEquals(600_000L, source.refreshIntervalMs)
        assertEquals(12, source.articleCount)
        assertEquals(3, source.unreadCount)
    }

    @Test
    fun articlePageMapsTheFilterAndTotalCountToTheRepository() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.page = ArticlePage(listOf(row("a1")), totalCount = 41)
        repository.nextToken = PageToken("reader-token")
        val dependencies = dependencies(repository)
        val token = PageToken("previous-page")

        val page = dependencies.articlePage(
            query = ReaderArticleQuery(filter = ReaderFilter.All),
            anchor = PageAnchor.After(token),
            limit = 20,
        ).getOrThrow()

        assertEquals(
            ArticlePageCall(
                feedSourceId = null,
                query = "",
                isRead = null,
                isBookmarked = null,
                limit = 20,
                anchor = PageAnchor.After(token),
                queryFingerprint = LocalPagingQueries.reader(null, "", null, null),
            ),
            repository.pageCalls.single(),
        )
        assertEquals(41, page.totalCount)
        assertEquals(PageToken("reader-token"), page.nextToken)
        assertEquals(1, page.items.size)
        storeAssertions(page.items.single())
    }

    @Test
    fun sourceFilterAndSearchArePassedAsRepositoryArguments() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository)

        dependencies.articlePage(
            query = ReaderArticleQuery(
                sourceId = "src-tech",
                filter = ReaderFilter.Unread,
                search = "排版",
            ),
            anchor = PageAnchor.Start,
            limit = 20,
        ).getOrThrow()
        dependencies.articlePage(
            query = ReaderArticleQuery(filter = ReaderFilter.Bookmarked),
            anchor = PageAnchor.Start,
            limit = 20,
        ).getOrThrow()

        val unread = repository.pageCalls[0]
        assertEquals("src-tech", unread.feedSourceId)
        assertEquals("排版", unread.query)
        assertEquals(false, unread.isRead)
        assertNull(unread.isBookmarked)

        val bookmarked = repository.pageCalls[1]
        assertNull(bookmarked.isRead)
        assertEquals(true, bookmarked.isBookmarked)
    }

    @Test
    fun blankTitleAndDescriptionAreHonestFallbacks() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.page = ArticlePage(listOf(row("a1", title = "", description = "")), 1)
        val dependencies = dependencies(repository)

        val item = dependencies.articlePage(
            ReaderArticleQuery(),
            PageAnchor.Start,
            20,
        ).getOrThrow().items.single()
        assertEquals("无标题文章", item.title)
        assertEquals("", item.excerpt)
    }

    @Test
    fun invalidPageArgumentsFailInsteadOfReading() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository)

        assertTrue(
            dependencies.articlePage(ReaderArticleQuery(), PageAnchor.Start, 0).isFailure,
        )
        assertTrue(repository.pageCalls.isEmpty())
    }

    @Test
    fun articleCountsMapTheRepositoryNumbersAndQuery() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.filterCounts = ArticleFilterCounts(all = 9, unread = 4, bookmarked = 2)
        val dependencies = dependencies(repository)

        val counts = dependencies.articleCounts(
            ReaderArticleQuery(sourceId = "src-tech", search = "排版"),
        ).getOrThrow()

        assertEquals(ReaderFilterCounts(all = 9, unread = 4, bookmarked = 2), counts)
        assertEquals("src-tech" to "排版", repository.countRequests.single())
    }

    @Test
    fun addSourceBuildsARepositoryRowWithAGeneratedId() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository, generatedId = "generated-id")

        val result = dependencies.addSource(
            ReaderSourceDraft(
                name = "  新订阅 ",
                url = "  https://new.example/feed.xml ",
                type = ReaderFeedType.Rss,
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
            ReaderSourceDraft(
                name = "JSON 源",
                url = "https://json.example/feed",
                type = ReaderFeedType.Json,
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
            ReaderSourceDraft(
                sourceId = "src-json",
                name = "新名称",
                url = "https://new.example/feed",
                type = ReaderFeedType.Json,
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
    fun updateSourceRefreshWritesThroughTheRepositoryAndPreservesOtherFields() = runTest {
        val repository = FakeReaderDomainRepository()
        repository.sources += FeedSource(
            id = "src-tech",
            name = "技术与生活",
            url = "https://tech.example/feed",
            type = FeedType.RSS,
            description = "描述",
            lastUpdate = 42L,
            autoRefresh = true,
            refreshInterval = 3_600_000L,
        )
        val dependencies = dependencies(repository)

        val saved = dependencies.updateSourceRefresh(
            sourceId = "src-tech",
            autoRefresh = false,
            refreshIntervalMs = 900_000L,
        ).getOrThrow()

        val updated = repository.updated.single()
        assertFalse(updated.autoRefresh)
        assertEquals(900_000L, updated.refreshInterval)
        assertEquals(42L, updated.lastUpdate)
        assertEquals("描述", updated.description)
        assertFalse(saved.autoRefresh)
        assertEquals(900_000L, saved.refreshIntervalMs)
    }

    @Test
    fun updateSourceRefreshRejectsInvalidIntervalsAndUnknownSources() = runTest {
        val repository = FakeReaderDomainRepository()
        val dependencies = dependencies(repository)

        assertTrue(
            dependencies.updateSourceRefresh("missing", true, 3_600_000L).isFailure,
        )
        repository.sources += FeedSource(
            id = "src-tech",
            name = "技术与生活",
            url = "https://tech.example/feed",
            type = FeedType.RSS,
        )
        assertTrue(
            dependencies.updateSourceRefresh("src-tech", true, 1_000L).isFailure,
        )
        assertTrue(repository.updated.isEmpty())
    }

    @Test
    fun updateWithoutAnIdFails() = runTest {
        val dependencies = dependencies(FakeReaderDomainRepository())

        val result = dependencies.updateSource(
            ReaderSourceDraft(
                name = "名称",
                url = "https://new.example/feed",
                type = ReaderFeedType.Rss,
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
            dependencies.exportSubscriptions(ReaderTransferFormat.Opml).getOrThrow(),
        )
        assertEquals(ReaderSubscriptionFormat.OPML, repository.exportFormat)

        val summary = dependencies.importSubscriptions(
            payload = "<opml/>",
            format = ReaderTransferFormat.Json,
        ).getOrThrow()
        assertEquals(2, summary.added)
        assertEquals(1, summary.updated)
        assertEquals(3, summary.skipped)
        assertEquals(ReaderSubscriptionFormat.JSON, repository.importFormat)
        assertEquals("<opml/>", repository.importPayload)
    }

    @Test
    fun schedulerStateIsMappedWithAFreshRunLabel() = runTest {
        val scheduler = FakeReaderRefreshScheduler()
        scheduler.state.value = ReaderSchedulerState(
            isRunning = true,
            dueCount = 2,
            refreshingSourceIds = setOf("src-tech"),
            lastRunEpochMillis = now - 60_000,
            lastFailures = mapOf("src-design" to "timeout"),
        )
        val dependencies = dependencies(FakeReaderDomainRepository(), scheduler = scheduler)

        val state = dependencies.observeScheduler().first()!!

        assertTrue(state.isRunning)
        assertEquals(2, state.dueCount)
        assertEquals(setOf("src-tech"), state.refreshingSourceIds)
        assertEquals(now - 60_000, state.lastRunEpochMillis)
        assertEquals("1 分钟前", state.lastRunLabel)
        assertEquals(mapOf("src-design" to "timeout"), state.lastFailures)
    }

    @Test
    fun withoutASchedulerTheAdapterReportsNullAndFailsDueRefresh() = runTest {
        val dependencies = dependencies(FakeReaderDomainRepository())

        assertNull(dependencies.observeScheduler().first())
        assertTrue(dependencies.refreshDueNow().isFailure)
    }

    @Test
    fun refreshDueNowDelegatesToTheScheduler() = runTest {
        val scheduler = FakeReaderRefreshScheduler()
        scheduler.report = ReaderRefreshReport(
            refreshedSourceIds = setOf("src-tech"),
            failures = mapOf("src-design" to "timeout"),
        )
        val dependencies = dependencies(FakeReaderDomainRepository(), scheduler = scheduler)

        val report = dependencies.refreshDueNow().getOrThrow()

        assertEquals(1, scheduler.refreshDueCalls)
        assertEquals(setOf("src-tech"), report.refreshedSourceIds)
        assertEquals("timeout", report.failures["src-design"])
    }

    @Test
    fun articleOpenShareAndCopyUseTheInjectedCallbacks() = runTest {
        val opened = mutableListOf<String>()
        val copied = mutableListOf<String>()
        val shared = mutableListOf<Pair<String, String>>()
        val dependencies = DomainReaderDependencies(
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

    private fun storeAssertions(item: ai.saniou.thread.feature.reader.ReaderArticle) {
        assertEquals("技术与生活", item.sourceName)
        assertEquals("排版实验", item.title)
        assertEquals("第一行 第二行", item.excerpt)
        assertEquals("2 小时前", item.publishedLabel)
        assertTrue(item.read)
        assertTrue(item.bookmarked)
        assertEquals("https://src-tech.example/a1", item.link)
    }

    private fun dependencies(
        repository: ReaderRepository,
        generatedId: String = "generated",
        scheduler: ReaderRefreshScheduler? = null,
    ): DomainReaderDependencies = DomainReaderDependencies(
        readerRepository = repository,
        scheduler = scheduler,
        newSourceId = { generatedId },
        nowMs = { now },
    )

    private fun row(
        id: String,
        title: String = "排版实验",
        description: String = "第一行\n第二行",
    ): ArticleWithSource = ArticleWithSource(
        article = DomainArticle(
            id = id,
            feedSourceId = "src-tech",
            title = title,
            description = description,
            content = "",
            link = "https://src-tech.example/$id",
            publishDate = Instant.fromEpochMilliseconds(now - 2 * 3_600_000),
            isRead = true,
            isBookmarked = true,
        ),
        sourceName = "技术与生活",
        sourceIconUrl = null,
    )
}

private data class ArticlePageCall(
    val feedSourceId: String?,
    val query: String,
    val isRead: Boolean?,
    val isBookmarked: Boolean?,
    val limit: Int,
    val anchor: PageAnchor,
    val queryFingerprint: String,
)

private class FakeReaderDomainRepository : ReaderRepository {
    val sources = mutableListOf<FeedSource>()
    var page: ArticlePage = ArticlePage(emptyList(), 0)
    var nextToken: PageToken? = null
    var filterCounts: ArticleFilterCounts = ArticleFilterCounts()
    val pageCalls = mutableListOf<ArticlePageCall>()
    val countRequests = mutableListOf<Pair<String?, String>>()
    val sourceCounts = mutableMapOf<String, Pair<Int, Int>>()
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
    ): Flow<PagingData<DomainArticle>> = emptyFlow()

    override suspend fun getArticle(id: String): DomainArticle? = null

    override suspend fun markArticleAsRead(id: String, isRead: Boolean) = Unit

    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) = Unit

    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> =
        flowOf(sourceCounts[feedSourceId] ?: (0 to 0))

    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> =
        emptyList()

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        request: PageRequest,
    ): Result<Page<ArticleWithSource>> {
        pageCalls += ArticlePageCall(
            feedSourceId = feedSourceId,
            query = query,
            isRead = isRead,
            isBookmarked = isBookmarked,
            limit = request.limit,
            anchor = request.anchor,
            queryFingerprint = request.queryFingerprint,
        )
        return Result.success(
            Page(
                items = page.items,
                next = nextToken,
                totalItems = page.totalCount.toLong(),
            ),
        )
    }

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage = error("the reader must not read offset pages")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts {
        countRequests += feedSourceId to query
        return filterCounts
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

private class FakeReaderRefreshScheduler : ReaderRefreshScheduler {
    override val state: MutableStateFlow<ReaderSchedulerState> =
        MutableStateFlow(ReaderSchedulerState())
    var report: ReaderRefreshReport = ReaderRefreshReport()
    var refreshDueCalls: Int = 0

    override fun start() = Unit

    override fun stop() = Unit

    override suspend fun refreshDueNow(): ReaderRefreshReport {
        refreshDueCalls += 1
        return report
    }
}
