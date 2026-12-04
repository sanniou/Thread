package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.reader.AddFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.DeleteFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.GetArticleCountsUseCase
import ai.saniou.thread.domain.usecase.reader.GetArticlesUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourcesUseCase
import ai.saniou.thread.domain.usecase.reader.MarkArticleAsReadUseCase
import ai.saniou.thread.domain.usecase.reader.ObserveReaderSchedulerUseCase
import ai.saniou.thread.domain.usecase.reader.UpdateFeedSourceUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

internal data class ArticlePagingCall(
    val feedSourceId: String?,
    val query: String,
    val isRead: Boolean?,
    val isBookmarked: Boolean?,
)

internal fun testFeedSource(
    id: String,
    name: String = id,
    isRefreshing: Boolean = false,
): FeedSource = FeedSource(
    id = id,
    name = name,
    url = "https://example.test/$id",
    type = FeedType.RSS,
    isRefreshing = isRefreshing,
)

internal fun testArticle(
    id: String = "article-1",
    isBookmarked: Boolean = false,
): Article = Article(
    id = id,
    feedSourceId = "source-1",
    title = "Title $id",
    description = "Description",
    content = "Content",
    link = "https://example.test/$id",
    publishDate = Instant.fromEpochMilliseconds(0),
    isBookmarked = isBookmarked,
)

internal fun testRefreshTask(
    key: String,
    status: ai.saniou.thread.domain.refresh.RefreshStatus,
    finishedAtEpochMillis: Long? = 0,
): RefreshTaskState = RefreshTaskState(
    key = key,
    label = key,
    status = status,
    attempt = 1,
    startedAtEpochMillis = 0,
    finishedAtEpochMillis = finishedAtEpochMillis,
)

internal class FakeReaderRepository : ReaderRepository {

    val sourceFlow = MutableStateFlow<List<FeedSource>>(emptyList())
    private val countFlows = mutableMapOf<String, MutableStateFlow<Pair<Int, Int>>>()

    val pagingCalls = mutableListOf<ArticlePagingCall>()
    val addedSources = mutableListOf<FeedSource>()
    val updatedSources = mutableListOf<FeedSource>()
    val deletedSourceIds = mutableListOf<String>()
    val readMarks = mutableListOf<Pair<String, Boolean>>()
    val bookmarkMarks = mutableListOf<Pair<String, Boolean>>()

    var pagingHandler: (ArticlePagingCall) -> Flow<PagingData<Article>> =
        { flowOf(PagingData.empty()) }
    var addHandler: suspend (FeedSource) -> Unit = {}
    var updateHandler: suspend (FeedSource) -> Unit = {}
    var deleteHandler: suspend (String) -> Unit = {}
    var markReadHandler: suspend (String, Boolean) -> Unit = { _, _ -> }
    var articleHandler: suspend (String) -> Article? = { null }
    var bookmarkHandler: suspend (String, Boolean) -> Unit = { _, _ -> }

    fun setSources(vararg sources: FeedSource) {
        sourceFlow.value = sources.toList()
    }

    fun setCounts(sourceId: String, unread: Int, total: Int) {
        countFlows.getOrPut(sourceId) { MutableStateFlow(0 to 0) }.value = unread to total
    }

    override fun getAllFeedSources(): Flow<List<FeedSource>> = sourceFlow

    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> =
        countFlows.getOrPut(feedSourceId) { MutableStateFlow(0 to 0) }

    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> {
        val call = ArticlePagingCall(feedSourceId, query, isRead, isBookmarked)
        pagingCalls += call
        return pagingHandler(call)
    }

    override suspend fun getFeedSource(id: String): FeedSource? =
        sourceFlow.value.firstOrNull { it.id == id }

    override suspend fun addFeedSource(feedSource: FeedSource) {
        addedSources += feedSource
        addHandler(feedSource)
    }

    override suspend fun updateFeedSource(feedSource: FeedSource) {
        updatedSources += feedSource
        updateHandler(feedSource)
    }

    override suspend fun deleteFeedSource(id: String) {
        deletedSourceIds += id
        deleteHandler(id)
    }

    override suspend fun getArticle(id: String): Article? = articleHandler(id)

    override suspend fun markArticleAsRead(id: String, isRead: Boolean) {
        readMarks += id to isRead
        markReadHandler(id, isRead)
    }

    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) {
        bookmarkMarks += id to isBookmarked
        bookmarkHandler(id, isBookmarked)
    }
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
        error("these fixtures only exercise the legacy offset page")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = ArticleFilterCounts()

    override suspend fun refreshAllFeeds(): ReaderRefreshReport = ReaderRefreshReport()

    override suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean): Result<Unit> =
        Result.success(Unit)

    override suspend fun exportSubscriptions(
        format: ReaderSubscriptionFormat,
    ): Result<String> = Result.failure(UnsupportedOperationException("unused"))

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> = Result.failure(UnsupportedOperationException("unused"))
}

internal class FakeProductActionExecutor : ProductActionExecutor {

    val requests = mutableListOf<ProductActionRequest>()

    var handler: suspend (ProductActionRequest) -> Result<ProductActionResult> =
        { Result.success(ProductActionResult(message = "ok")) }

    override val runningConflictKeys = MutableStateFlow<Set<String>>(emptySet())

    override suspend fun execute(request: ProductActionRequest): Result<ProductActionResult> {
        requests += request
        return handler(request)
    }
}

internal class FakeWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {

    val session = MutableStateFlow(initial)

    override fun observe(): Flow<WorkspaceSession> = session
    override suspend fun get(): WorkspaceSession = session.value
    override suspend fun save(session: WorkspaceSession) {
        this.session.value = session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        session.value = transform(session.value)
    }
}

internal class FakeRefreshCoordinator : RefreshCoordinator {

    override val states = MutableStateFlow<Map<String, RefreshTaskState>>(emptyMap())

    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> = operation()

    override fun clear(key: String) = Unit
}

internal class FakeReaderRefreshScheduler : ReaderRefreshScheduler {

    override val state = MutableStateFlow(ReaderSchedulerState())

    override fun start() = Unit
    override fun stop() = Unit
    override suspend fun refreshDueNow(): ReaderRefreshReport = ReaderRefreshReport()
}

internal fun testTransferMessages(): ReaderTransferMessages = ReaderTransferMessages(
    exportFailed = { "export failed" },
    importFailed = { "import failed" },
)

/** Fixed epoch millis handed to the reader persister so `updatedAtEpochMillis` is deterministic. */
internal const val READER_NOW_EPOCH_MILLIS: Long = 1_700_000_000_000L

/**
 * Builds the reader screen state holder from fakes. The same store feeds all three concern
 * holders, so tests observe the screen exactly like the ViewModel does.
 */
internal class ReaderHarness(
    val repository: FakeReaderRepository = FakeReaderRepository(),
    val executor: FakeProductActionExecutor = FakeProductActionExecutor(),
    val workspace: FakeWorkspaceSessionRepository = FakeWorkspaceSessionRepository(),
    val scheduler: FakeReaderRefreshScheduler = FakeReaderRefreshScheduler(),
    val coordinator: FakeRefreshCoordinator = FakeRefreshCoordinator(),
    val now: () -> Long = { READER_NOW_EPOCH_MILLIS },
) {

    fun create(scope: CoroutineScope): ReaderStateHolder {
        val persister = ReaderSessionPersister(UpdateWorkspaceSessionUseCase(workspace), scope, now)
        return ReaderStateHolder(
            sources = ReaderSourcesDependencies(
                getFeedSources = GetFeedSourcesUseCase(repository),
                getArticleCounts = GetArticleCountsUseCase(repository),
                observeScheduler = ObserveReaderSchedulerUseCase(scheduler),
                observeRefreshDiagnostics = ObserveRefreshDiagnosticsUseCase(coordinator),
                observeWorkspaceSession = ObserveWorkspaceSessionUseCase(workspace),
                sessionPersister = persister,
            ),
            articles = ReaderArticlesDependencies(
                getArticles = GetArticlesUseCase(repository),
                markArticleAsRead = MarkArticleAsReadUseCase(repository),
            ),
            actions = ReaderActionsDependencies(
                addFeedSource = AddFeedSourceUseCase(repository),
                updateFeedSource = UpdateFeedSourceUseCase(repository),
                deleteFeedSource = DeleteFeedSourceUseCase(repository),
                executeProductAction = ExecuteProductActionUseCase(executor),
                sessionPersister = persister,
                messages = testTransferMessages(),
            ),
            scope = scope,
        )
    }
}
