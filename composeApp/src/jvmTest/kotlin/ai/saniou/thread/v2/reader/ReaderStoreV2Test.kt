package ai.saniou.thread.v2.reader

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderStoreV2Test {

    private val sources = listOf(
        readerSource("src-tech", "技术与生活"),
        readerSource("src-design", "设计周刊"),
    )
    private val firstPage = listOf(
        readerArticle("a1", "src-tech", "技术与生活", "第一篇"),
        readerArticle("a2", "src-design", "设计周刊", "第二篇", read = true),
    )

    @Test
    fun startObservesSourcesAndLoadsTheFirstPageOnce() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = true)
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)

        store.start()
        store.start()
        advanceUntilIdle()

        assertEquals(listOf(0 to 2), dependencies.pageCalls)
        assertEquals(2, store.state.value.sources.size)
        assertTrue(store.state.value.sourcesLoaded)
        assertEquals(listOf("a1", "a2"), store.state.value.articles.map { it.id })
        assertTrue(store.state.value.hasMore)
        store.stop()
    }

    @Test
    fun loadMoreAppendsTheNextPageAndStopsAtTheLastPage() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = true)
        dependencies.pages[2] = ReaderArticlePageV2(
            listOf(readerArticle("a3", "src-tech", "技术与生活", "第三篇")),
            hasMore = false,
        )
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.LoadMore)
        advanceUntilIdle()
        assertEquals(listOf(0 to 2, 2 to 2), dependencies.pageCalls)
        assertEquals(3, store.state.value.articles.size)
        assertFalse(store.state.value.hasMore)
        store.stop()
    }

    @Test
    fun refreshAllSuccessReloadsAndClearsTheFlag() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
        dependencies.refreshAllResult = Result.success(
            ReaderRefreshReportV2(refreshedSourceIds = setOf("src-tech")),
        )
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.RefreshAll)
        advanceUntilIdle()

        assertEquals(1, dependencies.refreshAllCalls)
        assertFalse(store.state.value.refreshingAll)
        assertTrue(store.state.value.bannerMessage!!.contains("已刷新 1 个订阅源"))
        assertEquals(2, dependencies.pageCalls.size)
        store.stop()
    }

    @Test
    fun refreshFailureBecomesAWarningBanner() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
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
    fun addSourceReachesThePortAndClosesTheSheet() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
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
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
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
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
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

    @Test
    fun clickingAnArticleHandsTheIdToThePort() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
        val store = ReaderStoreV2(dependencies, this, pageSize = 2)
        store.start()
        advanceUntilIdle()

        store.dispatch(ReaderEventV2.ArticleClicked("a1"))
        assertEquals(listOf("a1"), dependencies.openedArticles)
        store.stop()
    }

    @Test
    fun addingAJsonSourceReachesThePortWithItsSelectorMap() = runTest {
        val dependencies = FakeReaderDependencies(sources)
        dependencies.pages[0] = ReaderArticlePageV2(firstPage, hasMore = false)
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

private class FakeReaderDependencies(
    sources: List<ReaderSourceV2>,
) : ReaderDependenciesV2 {
    private val sourceFlow = MutableStateFlow(sources)
    val pages = mutableMapOf<Int, ReaderArticlePageV2>()
    val pageCalls = mutableListOf<Pair<Int, Int>>()
    var refreshAllResult: Result<ReaderRefreshReportV2> =
        Result.success(ReaderRefreshReportV2())
    var refreshAllCalls: Int = 0
    var refreshSourceResult: Result<Unit> = Result.success(Unit)
    val refreshedSourceIds = mutableListOf<String>()
    val addDrafts = mutableListOf<ReaderSourceDraftV2>()
    var exportPayload: String = ""
    var exportFormat: ReaderTransferFormatV2? = null
    val copiedTexts = mutableListOf<String>()
    val openedArticles = mutableListOf<String>()

    override fun observeSources(): Flow<List<ReaderSourceV2>> = sourceFlow

    override suspend fun recentArticles(
        limit: Int,
        offset: Int,
    ): Result<ReaderArticlePageV2> {
        pageCalls += offset to limit
        return Result.success(pages[offset] ?: ReaderArticlePageV2(emptyList(), false))
    }

    override suspend fun refreshAll(): Result<ReaderRefreshReportV2> {
        refreshAllCalls += 1
        return refreshAllResult
    }

    override suspend fun refreshSource(sourceId: String): Result<Unit> {
        refreshedSourceIds += sourceId
        return refreshSourceResult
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

    override fun copyArticleLink(link: String) = Unit

    override fun shareArticle(title: String, link: String) = Unit

    override fun copyText(text: String) {
        copiedTexts += text
    }
}
