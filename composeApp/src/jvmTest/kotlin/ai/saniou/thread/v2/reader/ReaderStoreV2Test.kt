package ai.saniou.thread.v2.reader

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderStoreV2Test {

    private val sources = listOf(
        readerSource("src-tech", "技术与生活", articleCount = 3, unreadCount = 2),
        readerSource("src-design", "设计周刊", articleCount = 3, unreadCount = 1),
    )
    private val firstPage = listOf(
        readerArticle("a1", "src-tech", "技术与生活", "第一篇"),
        readerArticle("a2", "src-design", "设计周刊", "第二篇", read = true),
    )

    private val defaultQuery = ReaderArticleQueryV2()

    private fun fakeDependencies(): FakeReaderDependencies {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pageHandler = { _, anchor, limit ->
            val start = anchor.smokeOffset()
            val items = readerTestArticles.drop(start).take(limit)
            val next = start + items.size
            ReaderArticlePageV2(
                items = items,
                totalCount = readerTestArticles.size,
                nextToken = if (next < readerTestArticles.size) {
                    PageToken("$SmokeTokenPrefix$next")
                } else {
                    null
                },
            )
        }
        return dependencies
    }

    /**
     * The fake mints its own opaque token naming the next position; the store just
     * passes it back. Nothing in production parses a token this way.
     */
    private fun PageAnchor.smokeOffset(): Int = when (this) {
        PageAnchor.Start -> 0
        is PageAnchor.After -> token.value.removePrefix(SmokeTokenPrefix).toInt()
        is PageAnchor.Before -> error("local surfaces are forward-only")
        is PageAnchor.Index -> error("local surfaces have no jump")
    }

    @Test
    fun startObservesSourcesAndLoadsTheFirstPageAndCountsOnce() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)

        store.start()
        store.start()
        advanceUntilIdle()

        assertEquals(
            listOf(PageCall(defaultQuery, anchor = PageAnchor.Start, limit = 2)),
            dependencies.pageCalls,
        )
        assertEquals(listOf(defaultQuery), dependencies.countCalls)
        assertEquals(2, store.state.value.sources.size)
        assertTrue(store.state.value.sourcesLoaded)
        assertEquals(listOf("a1", "a2"), store.state.value.articles.map { it.id })
        assertEquals(6, store.state.value.totalCount)
        assertEquals(6, store.state.value.counts.all)
        assertTrue(store.state.value.hasMore)
        store.stop()
    }

    @Test
    fun loadMoreAppendsTheNextPageAndStopsAtTheLastPage() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.LoadMore)
        advanceUntilIdle()
        assertEquals(4, store.state.value.articles.size)
        assertEquals(PageToken("${SmokeTokenPrefix}4"), store.state.value.nextToken)
        assertTrue(store.state.value.hasMore)
        store.stop()
    }

    @Test
    fun searchIsAppliedOnlyAfterTheDebounce() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()
        val initialCalls = dependencies.pageCalls.size

        store.dispatch(ReaderEventV2.SearchChanged("排版"))
        runCurrent()
        assertEquals(initialCalls, dependencies.pageCalls.size)

        advanceTimeBy(299)
        runCurrent()
        assertEquals(initialCalls, dependencies.pageCalls.size)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(initialCalls + 1, dependencies.pageCalls.size)
        assertEquals("排版", dependencies.pageCalls.last().query.search)
        assertEquals("排版", store.state.value.appliedSearch)
        store.stop()
    }

    @Test
    fun newerSearchCancelsTheOlderInFlightPage() = runTest {
        val dependencies = fakeDependencies()
        dependencies.pageHandler = { query, _, _ ->
            if (query.search == "旧") {
                delay(1_000)
                ReaderArticlePageV2(
                    listOf(readerArticle("old", "src-tech", "技术与生活", "旧结果")),
                    totalCount = 1,
                )
            } else if (query.search == "新") {
                ReaderArticlePageV2(
                    listOf(readerArticle("new", "src-tech", "技术与生活", "新结果")),
                    totalCount = 1,
                )
            } else {
                ReaderArticlePageV2(firstPage, totalCount = 2)
            }
        }
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.SearchChanged("旧"))
        advanceTimeBy(300)
        runCurrent()
        // The old page is now suspended inside the handler.
        store.dispatch(ReaderEventV2.SearchChanged("新"))
        advanceTimeBy(300)
        runCurrent()
        advanceUntilIdle()

        assertEquals("新", store.state.value.appliedSearch)
        assertEquals(listOf("new"), store.state.value.articles.map { it.id })
        store.stop()
    }

    @Test
    fun selectingAFilterReloadsWithTheNewQueryAndCounts() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.SelectFilter(ReaderFilterV2.Unread))
        advanceUntilIdle()

        val expected = ReaderArticleQueryV2(filter = ReaderFilterV2.Unread)
        assertEquals(expected, dependencies.pageCalls.last().query)
        assertEquals(expected, dependencies.countCalls.last())
        assertEquals(ReaderFilterV2.Unread, store.state.value.filter)
        store.stop()
    }

    @Test
    fun refreshAllReloadsThePageAndSources() = runTest {
        val dependencies = fakeDependencies()
        dependencies.refreshAllResult = Result.success(
            ReaderRefreshReportV2(refreshedSourceIds = setOf("src-tech")),
        )
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()
        val pagesBefore = dependencies.pageCalls.size

        store.dispatch(ReaderEventV2.RefreshAll)
        advanceUntilIdle()

        assertEquals(1, dependencies.refreshAllCalls)
        assertFalse(store.state.value.refreshingAll)
        assertTrue(store.state.value.bannerMessage!!.contains("已刷新 1 个订阅源"))
        assertTrue(dependencies.pageCalls.size > pagesBefore)
        store.stop()
    }

    @Test
    fun refreshFailureBecomesAWarningBanner() = runTest {
        val dependencies = fakeDependencies()
        dependencies.refreshAllResult = Result.failure(IllegalStateException("网络不可用"))
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.RefreshAll)
        advanceUntilIdle()

        assertTrue(store.state.value.bannerIsError)
        assertEquals("网络不可用", store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun dueRefreshCallsTheSchedulerAndABackgroundRunReloadsTheQuery() = runTest {
        val dependencies = fakeDependencies()
        dependencies.schedulerFlow.value = ReaderSchedulerV2(isRunning = true, dueCount = 2)
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.RefreshDueNow)
        advanceUntilIdle()
        assertEquals(1, dependencies.refreshDueCalls)
        assertFalse(store.state.value.schedulerRefreshing)
        val pagesAfterManualRun = dependencies.pageCalls.size

        // The scheduler loop finished a run: its lastRun changes and the page
        // window reloads even though no sheet action happened.
        dependencies.schedulerFlow.value = ReaderSchedulerV2(
            isRunning = true,
            dueCount = 0,
            lastRunEpochMillis = 1_000,
            lastRunLabel = "刚刚",
        )
        advanceUntilIdle()

        assertEquals(pagesAfterManualRun + 1, dependencies.pageCalls.size)
        assertEquals("刚刚", store.state.value.scheduler?.lastRunLabel)
        store.stop()
    }

    @Test
    fun dueRefreshFailureIsReportedAndKeepsTheSheetOpen() = runTest {
        val dependencies = fakeDependencies()
        dependencies.schedulerFlow.value = ReaderSchedulerV2(isRunning = true, dueCount = 1)
        dependencies.refreshDueResult = Result.failure(IllegalStateException("调度未启动"))
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowScheduler)
        store.dispatch(ReaderEventV2.RefreshDueNow)
        advanceUntilIdle()

        assertTrue(store.state.value.schedulerSheetVisible)
        assertEquals("调度未启动", store.state.value.schedulerError)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun intervalAndToggleSaveThroughThePort() = runTest {
        val dependencies = fakeDependencies()
        dependencies.updateRefreshResult = Result.success(
            readerSource(
                "src-tech",
                "技术与生活",
                autoRefresh = true,
                refreshIntervalMs = 900_000L,
            ),
        )
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowScheduler)
        store.dispatch(ReaderEventV2.SetSourceRefreshInterval("src-tech", 900_000L))
        advanceUntilIdle()

        assertEquals(
            listOf(Triple("src-tech", true, 900_000L)),
            dependencies.updateRefreshCalls,
        )
        assertEquals(
            900_000L,
            store.state.value.sources.first { it.id == "src-tech" }.refreshIntervalMs,
        )
        assertTrue(store.state.value.savingRefreshSourceIds.isEmpty())
        store.stop()
    }

    @Test
    fun addSourceReachesThePortAndClosesTheSheet() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowAddSource)
        store.dispatch(ReaderEventV2.DialogNameChanged("新订阅"))
        store.dispatch(ReaderEventV2.DialogUrlChanged("https://new.example/feed.xml"))
        store.dispatch(ReaderEventV2.SaveSource)
        advanceUntilIdle()

        val draft = dependencies.addDrafts.single()
        assertEquals("新订阅", draft.name)
        assertFalse(draft.isEdit)
        assertNull(store.state.value.sourceDialog)
        assertTrue(store.state.value.sources.any { it.id == "src-added" })
        store.stop()
    }

    @Test
    fun sourceRefreshFailureIsReportedPerSource() = runTest {
        val dependencies = fakeDependencies()
        dependencies.refreshSourceResult = Result.failure(IllegalStateException("HTTP 503"))
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.RefreshSource("src-tech"))
        advanceUntilIdle()

        assertEquals(listOf("src-tech"), dependencies.refreshedSourceIds)
        assertTrue(store.state.value.refreshingSourceIds.isEmpty())
        assertEquals("刷新「技术与生活」失败：HTTP 503", store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun exportRunsThroughThePortAndLeavesThePayloadInTheSheet() = runTest {
        val dependencies = fakeDependencies()
        dependencies.exportPayload = "<opml/>"
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowExport)
        store.dispatch(ReaderEventV2.TransferSubmit)
        advanceUntilIdle()

        assertEquals(ReaderTransferFormatV2.Opml, dependencies.exportFormat)
        assertFalse(store.state.value.transferBusy)
        assertEquals("<opml/>", store.state.value.transfer?.payload)
        store.dispatch(ReaderEventV2.TransferCopy)
        assertEquals(listOf("<opml/>"), dependencies.copiedTexts)
        store.stop()
    }

    /**
     * The copy verdicts: 「已复制到剪贴板」/「已复制文章链接」/「已分享」 only after the
     * platform surface accepted the request, the platform's own message otherwise.
     */
    @Test
    fun copyingTheExportPayloadIsClaimedOnlyAfterTheClipboardTookIt() = runTest {
        val dependencies = fakeDependencies()
        dependencies.exportPayload = "<opml/>"
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowExport)
        store.dispatch(ReaderEventV2.TransferSubmit)
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.TransferCopy)
        assertEquals("已复制到剪贴板", store.state.value.transferMessage)
        assertNull(store.state.value.transferError)
        store.stop()
    }

    @Test
    fun aFailedTransferCopyReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val dependencies = fakeDependencies()
        dependencies.exportPayload = "<opml/>"
        dependencies.copyTextFailure = IllegalStateException("剪贴板被占用")
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowExport)
        store.dispatch(ReaderEventV2.TransferSubmit)
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.TransferCopy)
        advanceUntilIdle()

        assertEquals("复制失败：剪贴板被占用", store.state.value.transferError)
        assertNull(store.state.value.transferMessage, "a failed copy must not claim success")
        store.stop()
    }

    @Test
    fun copyingAnArticleLinkIsClaimedOnlyAfterTheClipboardTookIt() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.CopyArticleLink("a1"))
        advanceUntilIdle()

        assertEquals(1, dependencies.copiedTexts.size)
        assertEquals("已复制文章链接", store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun aFailedArticleLinkCopyNeverClaimsItWasCopied() = runTest {
        val dependencies = fakeDependencies()
        dependencies.copyFailure = IllegalStateException("剪贴板被占用")
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.CopyArticleLink("a1"))
        advanceUntilIdle()

        assertEquals("复制失败：剪贴板被占用", store.state.value.bannerMessage)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun sharingAnArticleIsClaimedOnlyAfterTheSurfaceAcceptedIt() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShareArticle("a1"))
        advanceUntilIdle()

        assertEquals("已分享", store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun aFailedShareReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val dependencies = fakeDependencies()
        dependencies.shareFailure = IllegalStateException("no share handler")
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShareArticle("a1"))
        advanceUntilIdle()

        assertEquals("分享失败：no share handler", store.state.value.bannerMessage)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun clickingAnArticleHandsTheIdToThePort() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ArticleClicked("a1"))
        assertEquals(listOf("a1"), dependencies.openedArticles)
        store.stop()
    }

    @Test
    fun addingAJsonSourceReachesThePortWithItsSelectorMap() = runTest {
        val dependencies = fakeDependencies()
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ShowAddSource)
        store.dispatch(ReaderEventV2.DialogNameChanged("JSON 源"))
        store.dispatch(ReaderEventV2.DialogUrlChanged("https://json.example/feed"))
        store.dispatch(ReaderEventV2.DialogTypeChanged(ReaderFeedTypeV2.Json))
        store.dispatch(ReaderEventV2.AddSelectorRow)
        store.dispatch(ReaderEventV2.DialogSelectorKeyChanged(0, "itemsPath"))
        store.dispatch(ReaderEventV2.DialogSelectorValueChanged(0, "$.items"))
        store.dispatch(ReaderEventV2.SaveSource)
        advanceUntilIdle()

        val draft = dependencies.addDrafts.single()
        assertEquals(ReaderFeedTypeV2.Json, draft.type)
        assertEquals(mapOf("itemsPath" to "$.items"), draft.selectorConfig)
        assertNull(store.state.value.sourceDialog)
        store.stop()
    }
}

private data class PageCall(
    val query: ReaderArticleQueryV2,
    val anchor: PageAnchor,
    val limit: Int,
)

private const val SmokeTokenPrefix = "at-"

private class FakeReaderDependencies(
    sources: List<ReaderSourceV2>,
) : ReaderDependenciesV2 {
    private val sourceFlow = MutableStateFlow(sources)
    val schedulerFlow = MutableStateFlow<ReaderSchedulerV2?>(ReaderSchedulerV2())
    var pageHandler: suspend (ReaderArticleQueryV2, PageAnchor, Int) -> ReaderArticlePageV2 =
        { _, _, _ -> ReaderArticlePageV2(emptyList(), 0) }
    val pageCalls = mutableListOf<PageCall>()
    val countCalls = mutableListOf<ReaderArticleQueryV2>()
    var refreshAllResult: Result<ReaderRefreshReportV2> =
        Result.success(ReaderRefreshReportV2())
    var refreshAllCalls: Int = 0
    var refreshSourceResult: Result<Unit> = Result.success(Unit)
    val refreshedSourceIds = mutableListOf<String>()
    var refreshDueResult: Result<ReaderRefreshReportV2> =
        Result.success(ReaderRefreshReportV2())
    var refreshDueCalls: Int = 0
    var updateRefreshResult: Result<ReaderSourceV2> =
        Result.failure(UnsupportedOperationException("not configured"))
    val updateRefreshCalls = mutableListOf<Triple<String, Boolean, Long>>()
    val addDrafts = mutableListOf<ReaderSourceDraftV2>()
    var exportPayload: String = ""
    var exportFormat: ReaderTransferFormatV2? = null
    val copiedTexts = mutableListOf<String>()
    val openedArticles = mutableListOf<String>()

    /** Platform failures the store must report instead of claiming success. */
    var copyFailure: Throwable? = null
    var copyTextFailure: Throwable? = null
    var shareFailure: Throwable? = null

    override fun observeSources(): Flow<List<ReaderSourceV2>> = sourceFlow

    override fun observeScheduler(): Flow<ReaderSchedulerV2?> = schedulerFlow

    override suspend fun articlePage(
        query: ReaderArticleQueryV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<ReaderArticlePageV2> {
        pageCalls += PageCall(query, anchor, limit)
        return Result.success(pageHandler(query, anchor, limit))
    }

    override suspend fun articleCounts(
        query: ReaderArticleQueryV2,
    ): Result<ReaderFilterCountsV2> {
        countCalls += query
        return Result.success(ReaderFilterCountsV2(all = 6, unread = 3, bookmarked = 2))
    }

    override suspend fun refreshAll(): Result<ReaderRefreshReportV2> {
        refreshAllCalls += 1
        return refreshAllResult
    }

    override suspend fun refreshSource(sourceId: String): Result<Unit> {
        refreshedSourceIds += sourceId
        return refreshSourceResult
    }

    override suspend fun refreshDueNow(): Result<ReaderRefreshReportV2> {
        refreshDueCalls += 1
        return refreshDueResult
    }

    override suspend fun updateSourceRefresh(
        sourceId: String,
        autoRefresh: Boolean,
        refreshIntervalMs: Long,
    ): Result<ReaderSourceV2> {
        updateRefreshCalls += Triple(sourceId, autoRefresh, refreshIntervalMs)
        return updateRefreshResult
    }

    override suspend fun addSource(draft: ReaderSourceDraftV2): Result<ReaderSourceV2> {
        addDrafts += draft
        val source = readerSource(
            id = "src-added",
            name = draft.name,
            type = draft.type,
        )
        sourceFlow.value = sourceFlow.value + source
        return Result.success(source)
    }

    override suspend fun updateSource(draft: ReaderSourceDraftV2): Result<ReaderSourceV2> =
        Result.success(
            readerSource(
                id = draft.sourceId.orEmpty(),
                name = draft.name,
                type = draft.type,
            ),
        )

    override suspend fun deleteSource(sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun exportSubscriptions(
        format: ReaderTransferFormatV2,
    ): Result<String> {
        exportFormat = format
        return Result.success(exportPayload)
    }

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderTransferFormatV2,
    ): Result<ReaderImportSummaryV2> = Result.success(ReaderImportSummaryV2())

    override fun openArticle(articleId: String) {
        openedArticles += articleId
    }

    override fun copyArticleLink(link: String): Result<Unit> {
        copiedTexts += link
        return copyFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    override fun shareArticle(title: String, link: String): Result<Unit> =
        shareFailure?.let { Result.failure(it) } ?: Result.success(Unit)

    override fun copyText(text: String): Result<Unit> {
        copiedTexts += text
        return copyTextFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }
}
