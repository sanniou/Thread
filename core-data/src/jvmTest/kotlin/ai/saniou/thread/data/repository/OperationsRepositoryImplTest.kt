package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.forum.Comment
import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshFailureKind
import ai.saniou.thread.domain.refresh.RefreshHistory
import ai.saniou.thread.domain.refresh.RefreshHistoryRepository
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshStatus
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.ReaderRepository
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class OperationsRepositoryImplTest {
    @Test
    fun snapshotCombinesForumAndReaderCacheStateIntoSortedHealthRows() = runBlocking {
        TestDb().use { db ->
            insertForumCache(db)
            insertReaderCache(db)
            val catalog = TestSourceCatalog(
                descriptors = listOf(
                    SourceDescriptor("nmb", SourceType.NMB, "NMB"),
                    SourceDescriptor("disabled", SourceType.NMB, "Disabled", enabled = false),
                ),
                sources = listOf(TestSource(id = "nmb")),
            )
            val coordinator = RecordingRefreshCoordinator(
                mapOf(
                    "forum:nmb:catalog" to task("forum:nmb:catalog", RefreshStatus.SUCCEEDED, attempt = 2),
                    "reader:feed" to task("reader:feed", RefreshStatus.RUNNING),
                    "reader:offline" to task("reader:offline", RefreshStatus.FAILED, RefreshFailureKind.OFFLINE, "no network"),
                )
            )
            val history = RecordingRefreshHistory(
                mapOf(
                    "forum:nmb:catalog" to RefreshHistory(
                        key = "forum:nmb:catalog",
                        label = "NMB",
                        lastAttemptAtEpochMillis = 100,
                        lastSuccessAtEpochMillis = 100,
                        consecutiveFailureCount = 0,
                    ),
                    "reader:offline" to RefreshHistory(
                        key = "reader:offline",
                        label = "Offline",
                        lastAttemptAtEpochMillis = 90,
                        consecutiveFailureCount = 3,
                        failureKind = RefreshFailureKind.OFFLINE,
                        message = "still offline",
                    ),
                )
            )
            val repository = OperationsRepositoryImpl(
                database = db.database,
                sourceCatalog = catalog,
                readerRepository = FakeReaderRepository(
                    listOf(
                        feedSource("feed", "Feed", lastUpdate = 100),
                        feedSource("offline", "Offline", lastUpdate = 50),
                    )
                ),
                refreshCoordinator = coordinator,
                refreshHistoryRepository = history,
            )

            val snapshot = repository.observe().first()

            val byId = snapshot.sources.associateBy { it.id }
            assertEquals(SourceOperationalState.READY, byId.getValue("nmb").state)
            assertEquals(SourceOperationalState.DISABLED, byId.getValue("disabled").state)
            assertEquals(SourceOperationalState.REFRESHING, byId.getValue("feed").state)
            assertEquals(SourceOperationalState.OFFLINE, byId.getValue("offline").state)
            assertEquals(ContentSourceKind.FORUM, byId.getValue("nmb").kind)
            assertEquals(ContentSourceKind.READER, byId.getValue("feed").kind)
            assertEquals(2L, byId.getValue("nmb").primaryItemCount)
            assertEquals(1L, byId.getValue("nmb").secondaryItemCount)
            assertEquals(500L, byId.getValue("nmb").lastContentAtEpochMillis)
            assertEquals(2L, byId.getValue("feed").primaryItemCount)
            assertEquals(3, byId.getValue("offline").consecutiveFailureCount)
            assertEquals(1, snapshot.activeRefreshCount)
            assertEquals(1, snapshot.failedRefreshCount)
            assertEquals(5L, snapshot.cachedItemCount)
            assertTrue(snapshot.storageDirectory.isNotBlank())
            assertEquals(listOf("disabled", "nmb", "feed", "offline"), snapshot.sources.map { it.id })
        }
    }

    @Test
    fun diagnosticExportIsRedactedAndCountsSources() = runBlocking {
        TestDb().use { db ->
            insertForumCache(db)
            val history = RecordingRefreshHistory(
                mapOf(
                    "forum:nmb:catalog" to RefreshHistory(
                        key = "forum:nmb:catalog",
                        label = "NMB token=super-secret",
                        lastAttemptAtEpochMillis = 10,
                        consecutiveFailureCount = 1,
                        failureKind = RefreshFailureKind.AUTHENTICATION,
                        message = "token=super-secret",
                    ),
                )
            )
            val repository = OperationsRepositoryImpl(
                database = db.database,
                sourceCatalog = TestSourceCatalog(
                    descriptors = listOf(SourceDescriptor("nmb", SourceType.NMB, "NMB")),
                    sources = listOf(TestSource(id = "nmb", name = "NMB")),
                ),
                readerRepository = FakeReaderRepository(emptyList()),
                refreshCoordinator = RecordingRefreshCoordinator(emptyMap()),
                refreshHistoryRepository = history,
            )

            val export = repository.exportDiagnostic()

            assertEquals(1, export.sourceCount)
            assertTrue(export.redacted)
            assertTrue(export.generatedAtEpochMillis > 0)
            assertFalse("super-secret" in export.payload)
            assertTrue("[REDACTED]" in export.payload)
            assertTrue("\"formatVersion\": 1" in export.payload)
        }
    }

    @Test
    fun clearRefreshDiagnosticClearsMatchingTasksAndSourceHistory() = runBlocking {
        TestDb().use { db ->
            val coordinator = RecordingRefreshCoordinator(
                mapOf(
                    "forum:nmb:catalog" to task("forum:nmb:catalog", RefreshStatus.FAILED),
                    "forum:other:catalog" to task("forum:other:catalog", RefreshStatus.FAILED),
                    "reader:nmb" to task("reader:nmb", RefreshStatus.FAILED),
                )
            )
            val history = RecordingRefreshHistory(emptyMap())
            val repository = OperationsRepositoryImpl(
                database = db.database,
                sourceCatalog = TestSourceCatalog(),
                readerRepository = FakeReaderRepository(emptyList()),
                refreshCoordinator = coordinator,
                refreshHistoryRepository = history,
            )

            repository.clearRefreshDiagnostic("nmb")

            assertEquals(listOf("forum:nmb:catalog", "reader:nmb"), coordinator.cleared)
            assertEquals(listOf("nmb"), history.clearedSources)
        }
    }

    private fun task(
        key: String,
        status: RefreshStatus,
        failureKind: RefreshFailureKind? = null,
        message: String? = null,
        attempt: Int = 1,
    ) = RefreshTaskState(
        key = key,
        label = key,
        status = status,
        attempt = attempt,
        startedAtEpochMillis = 10,
        finishedAtEpochMillis = if (status == RefreshStatus.RUNNING) null else 20,
        failureKind = failureKind,
        message = message,
    )

    private suspend fun insertForumCache(db: TestDb) {
        db.database.topicQueries.upsertTopic(
            Topic(
                id = "t1", sourceId = "nmb", channelId = "4", commentCount = 0,
                authorId = "a", authorName = "A", title = "One", content = null, summary = null,
                agreeCount = null, disagreeCount = null, isCollected = null,
                createdAt = 100, lastReplyAt = 500, lastVisitedAt = null, lastViewedCommentId = null,
            )
        )
        db.database.topicQueries.upsertTopic(
            Topic(
                id = "t2", sourceId = "nmb", channelId = "4", commentCount = 0,
                authorId = "a", authorName = "A", title = "Two", content = null, summary = null,
                agreeCount = null, disagreeCount = null, isCollected = null,
                createdAt = 200, lastReplyAt = 400, lastVisitedAt = null, lastViewedCommentId = null,
            )
        )
        db.database.commentQueries.upsertComment(
            Comment(
                id = "c1", sourceId = "nmb", topicId = "t1", page = 1, userHash = "h",
                admin = 0, title = null, createdAt = 10, content = "reply", authorName = "A",
                floor = 1, replyToId = null, agreeCount = null, disagreeCount = null,
                subCommentCount = 0, authorLevel = null, isPo = false,
            )
        )
    }

    private suspend fun insertReaderCache(db: TestDb) {
        db.database.feedSourceQueries.insertFeedSource(
            id = "feed", name = "Feed", url = "https://reader.test/rss", type = "RSS",
            description = null, iconUrl = null, lastUpdate = 100, selectorConfig = null,
            autoRefresh = 0, refreshInterval = 60_000,
        )
        db.database.articleQueries.insertArticle(
            id = "a1", feedSourceId = "feed", title = "A1", description = "", content = "",
            link = "https://reader.test/a1", author = null, publishDate = 10,
            isRead = 0, isBookmarked = 0, imageUrl = null, rawContent = null,
        )
        db.database.articleQueries.insertArticle(
            id = "a2", feedSourceId = "feed", title = "A2", description = "", content = "",
            link = "https://reader.test/a2", author = null, publishDate = 20,
            isRead = 1, isBookmarked = 0, imageUrl = null, rawContent = null,
        )
    }

    private fun feedSource(id: String, name: String, lastUpdate: Long) = FeedSource(
        id = id,
        name = name,
        url = "https://reader.test/$id",
        type = FeedType.RSS,
        lastUpdate = lastUpdate,
        refreshInterval = 60_000,
    )
}

private class RecordingRefreshCoordinator(
    initial: Map<String, RefreshTaskState>,
) : RefreshCoordinator {
    private val mutableStates = MutableStateFlow(initial)
    override val states: StateFlow<Map<String, RefreshTaskState>> = mutableStates
    val cleared = mutableListOf<String>()

    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> = operation()

    override fun clear(key: String) {
        cleared += key
        mutableStates.value = mutableStates.value - key
    }
}

private class RecordingRefreshHistory(
    initial: Map<String, RefreshHistory>,
) : RefreshHistoryRepository {
    private val mutable = MutableStateFlow(initial)
    val clearedSources = mutableListOf<String>()
    override fun observe(): Flow<Map<String, RefreshHistory>> = mutable

    override suspend fun recordSuccess(key: String, label: String, finishedAtEpochMillis: Long) = Unit

    override suspend fun recordFailure(
        key: String,
        label: String,
        finishedAtEpochMillis: Long,
        kind: RefreshFailureKind,
        message: String,
    ) = Unit

    override suspend fun clearSource(sourceId: String) {
        clearedSources += sourceId
    }
}

private class FakeReaderRepository(
    private val sources: List<FeedSource>,
) : ReaderRepository {
    override fun getAllFeedSources(): Flow<List<FeedSource>> = flowOf(sources)
    override suspend fun getFeedSource(id: String): FeedSource? = sources.firstOrNull { it.id == id }
    override suspend fun addFeedSource(feedSource: FeedSource) = unsupportedUnit()
    override suspend fun updateFeedSource(feedSource: FeedSource) = unsupportedUnit()
    override suspend fun deleteFeedSource(id: String) = unsupportedUnit()
    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> = unsupported()
    override suspend fun getArticle(id: String): Article? = unsupported()
    override suspend fun markArticleAsRead(id: String, isRead: Boolean) = unsupportedUnit()
    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) = unsupportedUnit()
    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> = unsupported()
    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> = unsupported()

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage = unsupported()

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
    ): ArticleFilterCounts = unsupported()

    override suspend fun refreshAllFeeds(): ReaderRefreshReport = unsupported()
    override suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean): Result<Unit> = unsupported()
    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> = unsupported()
    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> = unsupported()

    private fun <T> unsupported(): T = error("FakeReaderRepository does not implement this operation")

    private fun unsupportedUnit(): Unit = error("FakeReaderRepository does not implement this operation")
}
