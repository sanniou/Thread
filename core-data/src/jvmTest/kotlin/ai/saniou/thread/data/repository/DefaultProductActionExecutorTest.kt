package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.activity.ProductActionConflictException
import ai.saniou.thread.domain.model.activity.ProductActionRecord
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionStatus
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.operations.DiagnosticExport
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.sync.SyncContentSummary
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.repository.ChannelRepository
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ProductActionHistoryRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.SyncRepository
import androidx.paging.PagingData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Boundary tests for [DefaultProductActionExecutor]: conflict gating, repository routing,
 * success/failure history records and the release of the running key.
 */
class DefaultProductActionExecutorTest {

    @Test
    fun forumRefreshCallsTheChannelRepositoryAndRecordsHistory() = runTest {
        val harness = ExecutorHarness()

        val result = harness.executor.execute(
            ProductActionRequest(
                type = ProductActionType.REFRESH_SOURCE,
                sourceId = "tieba",
                sourceKind = ContentSourceKind.FORUM,
            ),
        )

        assertTrue(result.isSuccess)
        assertEquals(listOf("tieba"), harness.channels.fetchCalls)
        assertEquals(
            listOf(ProductActionStatus.RUNNING, ProductActionStatus.SUCCEEDED),
            harness.history.records.map(ProductActionRecord::status),
        )
        assertEquals("source:tieba", harness.history.records.first().conflictKey)
        assertTrue(harness.executor.runningConflictKeys.value.isEmpty())
    }

    @Test
    fun readerRefreshRoutesToTheReaderRepository() = runTest {
        val harness = ExecutorHarness()

        val result = harness.executor.execute(
            ProductActionRequest(
                type = ProductActionType.REFRESH_SOURCE,
                sourceId = "feed-1",
                sourceKind = ContentSourceKind.READER,
            ),
        )

        assertTrue(result.isSuccess)
        assertEquals(listOf("feed-1"), harness.reader.refreshCalls)
        assertTrue(harness.channels.fetchCalls.isEmpty())
    }

    @Test
    fun concurrentRequestsWithTheSameConflictKeyAreRejected() = runTest {
        val gate = CompletableDeferred<Result<Unit>>()
        val harness = ExecutorHarness(channelGate = gate)
        val request = ProductActionRequest(
            type = ProductActionType.REFRESH_SOURCE,
            sourceId = "tieba",
            sourceKind = ContentSourceKind.FORUM,
        )

        val first = launch { harness.executor.execute(request) }
        runCurrent()
        assertEquals(setOf("source:tieba"), harness.executor.runningConflictKeys.value)

        val second = harness.executor.execute(request)
        assertIs<ProductActionConflictException>(second.exceptionOrNull())
        assertEquals("source:tieba", second.exceptionOrNull()?.message?.substringAfter("："))

        gate.complete(Result.success(Unit))
        runCurrent()
        first.join()
        assertTrue(harness.executor.runningConflictKeys.value.isEmpty())
    }

    @Test
    fun failuresAreRecordedAndTheConflictKeyIsReleased() = runTest {
        val harness = ExecutorHarness(
            channelResult = Result.failure(IllegalStateException("network down")),
        )

        val result = harness.executor.execute(
            ProductActionRequest(
                type = ProductActionType.REFRESH_SOURCE,
                sourceId = "tieba",
                sourceKind = ContentSourceKind.FORUM,
            ),
        )

        assertTrue(result.isFailure)
        assertEquals(
            listOf(ProductActionStatus.RUNNING, ProductActionStatus.FAILED),
            harness.history.records.map(ProductActionRecord::status),
        )
        assertEquals("network down", harness.history.records.last().message)
        assertTrue(harness.executor.runningConflictKeys.value.isEmpty())
    }

    @Test
    fun missingRoutingFieldsFailBeforeTouchingARepository() = runTest {
        val harness = ExecutorHarness()

        val result = harness.executor.execute(
            ProductActionRequest(type = ProductActionType.REFRESH_SOURCE, sourceId = "tieba"),
        )

        assertTrue(result.isFailure)
        assertEquals("缺少来源类型", result.exceptionOrNull()?.message)
        assertTrue(harness.channels.fetchCalls.isEmpty())
        assertEquals(ProductActionStatus.FAILED, harness.history.records.last().status)
    }

    @Test
    fun sourceEnableAndDiagnosticsRouteToTheOwningCollaborator() = runTest {
        val harness = ExecutorHarness()

        harness.executor.execute(
            ProductActionRequest(
                type = ProductActionType.SET_SOURCE_ENABLED,
                sourceId = "tieba",
                enabledValue = false,
            ),
        )
        harness.executor.execute(
            ProductActionRequest(
                type = ProductActionType.CLEAR_SOURCE_DIAGNOSTIC,
                sourceId = "tieba",
            ),
        )
        harness.executor.execute(
            ProductActionRequest(type = ProductActionType.EXPORT_DIAGNOSTIC),
        )
        harness.executor.execute(
            ProductActionRequest(
                type = ProductActionType.DISCARD_DRAFT,
                draftKey = PostDraftKey("tieba", PostDraftTargetKind.TOPIC, "topic-1"),
            ),
        )

        assertEquals(false, harness.catalog.descriptors.value.single().enabled)
        assertEquals(listOf("tieba"), harness.operations.cleared)
        assertEquals(1, harness.operations.exports)
        assertEquals(1, harness.drafts.discarded.size)
    }
}

private class ExecutorHarness(
    channelResult: Result<Unit> = Result.success(Unit),
    private val channelGate: CompletableDeferred<Result<Unit>>? = null,
) {
    val channels = ExecutorFakeChannelRepository(channelResult, channelGate)
    val reader = ExecutorFakeReaderRepository()
    val catalog = TestSourceCatalog(
        descriptors = listOf(
            SourceDescriptor(
                id = "tieba",
                type = SourceType.TIEBA,
                displayName = "贴吧",
            ),
        ),
    )
    val operations = ExecutorFakeOperationsRepository()
    val sync = ExecutorFakeSyncRepository()
    val drafts = ExecutorFakeDraftRepository()
    val history = ExecutorFakeActionHistory()

    val executor = DefaultProductActionExecutor(
        channelRepository = channels,
        readerRepository = reader,
        sourceCatalog = catalog,
        operationsRepository = operations,
        syncRepository = sync,
        postDraftRepository = drafts,
        historyRepository = history,
    )
}

private class ExecutorFakeChannelRepository(
    private val result: Result<Unit>,
    private val gate: CompletableDeferred<Result<Unit>>? = null,
) : ChannelRepository {
    val fetchCalls = mutableListOf<String>()

    override fun getChannels(sourceId: String): Flow<List<Channel>> = flowOf(emptyList())
    override fun getRecentChannels(sourceId: String, limit: Long): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(sourceId: String, forceRefresh: Boolean): Result<Unit> {
        fetchCalls += sourceId
        return gate?.await() ?: result
    }

    override fun getChannelTopicsPaging(
        sourceId: String,
        channelId: String,
        isTimeline: Boolean,
        initialPage: Int,
    ): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun getChannelName(sourceId: String, channelId: String): Flow<String?> = flowOf(null)
    override fun getChannelDetail(sourceId: String, channelId: String): Flow<Channel?> = flowOf(null)
    override suspend fun saveLastOpenedChannel(channel: Channel?) = Unit
    override suspend fun getLastOpenedChannel(): Channel? = null
    override suspend fun setFallbackMode(sourceId: String, channelId: String, enabled: Boolean) = Unit
}

private class ExecutorFakeReaderRepository : ReaderRepository {
    val refreshCalls = mutableListOf<String>()
    var report = ReaderRefreshReport()

    override fun getAllFeedSources(): Flow<List<FeedSource>> = flowOf(emptyList())
    override suspend fun getFeedSource(id: String): FeedSource? = null
    override suspend fun addFeedSource(feedSource: FeedSource) = Unit
    override suspend fun updateFeedSource(feedSource: FeedSource) = Unit
    override suspend fun deleteFeedSource(id: String) = Unit
    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> = flowOf(PagingData.empty())

    override suspend fun getArticle(id: String): Article? = null
    override suspend fun markArticleAsRead(id: String, isRead: Boolean) = Unit
    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) = Unit
    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> = flowOf(0 to 0)
    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> =
        emptyList()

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
    ): Result<ai.saniou.thread.domain.paging.Page<ai.saniou.thread.domain.model.reader.ArticleWithSource>> =
        error("these fakes only exercise the legacy offset page")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = ArticleFilterCounts()

    override suspend fun refreshAllFeeds(): ReaderRefreshReport = report

    override suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean): Result<Unit> {
        refreshCalls += feedSourceId
        return Result.success(Unit)
    }

    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> =
        Result.success("export")

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> = Result.failure(UnsupportedOperationException("not used"))
}

private class ExecutorFakeOperationsRepository : OperationsRepository {
    val cleared = mutableListOf<String>()
    var exports = 0

    override fun observe(): Flow<OperationsSnapshot> = flowOf(OperationsSnapshot())

    override suspend fun clearRefreshDiagnostic(sourceId: String) {
        cleared += sourceId
    }

    override suspend fun exportDiagnostic(): DiagnosticExport {
        exports += 1
        return DiagnosticExport(payload = "{}", generatedAtEpochMillis = 0, sourceCount = 0)
    }
}

private class ExecutorFakeSyncRepository : SyncRepository {
    override suspend fun exportUserData(): Result<UserDataExport> = Result.failure(
        UnsupportedOperationException("not used"),
    )

    override suspend fun importUserData(payload: String): Result<UserDataImportReport> =
        Result.success(
            UserDataImportReport(
                importedAtEpochMillis = 0,
                summary = SyncContentSummary(
                    sourceCount = 0,
                    feedSourceCount = 0,
                    bookmarkCount = 0,
                    articleStateCount = 0,
                    settingCount = 0,
                ),
                sourceIds = emptySet(),
                feedSourceIds = emptySet(),
            ),
        )

    override fun observeWebDavConfig(): Flow<WebDavConfig?> = flowOf(null)

    override suspend fun saveWebDavConfig(config: WebDavConfig?) = Unit

    override suspend fun backupToWebDav(force: Boolean): Result<UserDataExport> =
        Result.failure(UnsupportedOperationException("not used"))

    override suspend fun restoreFromWebDav(): Result<UserDataImportReport> =
        Result.failure(UnsupportedOperationException("not used"))
}

private class ExecutorFakeDraftRepository : PostDraftRepository {
    val discarded = mutableListOf<PostDraftKey>()

    override fun observeAll(): Flow<List<ai.saniou.thread.domain.model.forum.SavedPostDraft>> =
        flowOf(emptyList())

    override suspend fun get(
        key: PostDraftKey,
    ): ai.saniou.thread.domain.model.forum.SavedPostDraft? = null

    override suspend fun save(draft: ai.saniou.thread.domain.model.forum.SavedPostDraft) = Unit

    override suspend fun discard(key: PostDraftKey) {
        discarded += key
    }
}

private class ExecutorFakeActionHistory : ProductActionHistoryRepository {
    val records = mutableListOf<ProductActionRecord>()

    override fun observe(): Flow<List<ProductActionRecord>> = flowOf(records)

    override suspend fun upsert(record: ProductActionRecord) {
        records += record
    }

    override suspend fun clearCompleted() = Unit
}
