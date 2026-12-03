package ai.saniou.thread.feature

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.operations.DiagnosticExport
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.repository.TagRepository
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.coroutines.CoroutineContext

/**
 * Runs a Compose-app ViewModel adapter test with `Dispatchers.Main` replaced by the test
 * scheduler, because Voyager's `screenModelScope` captures `Dispatchers.Main.immediate`.
 *
 * Voyager's scope is a standalone `SupervisorJob()` only cancelled when the owning Screen is
 * disposed, so models created directly by a test outlive `runTest`. After `resetMain()` their
 * coroutines dispatch on the real (AWT) main dispatcher while the next test calls `setMain()`,
 * which `TestMainDispatcher` reports as "Dispatchers.Main is used concurrently with setting it".
 * [LeakGuardedMainDispatcher] cancels the coroutines started by the test before Main is reset.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runAppViewModelTest(body: suspend TestScope.() -> Unit) = runTest {
    val mainDispatcher = LeakGuardedMainDispatcher(
        delegate = StandardTestDispatcher(testScheduler),
        testRootJob = coroutineContext[Job],
    )
    Dispatchers.setMain(mainDispatcher)
    try {
        body()
    } finally {
        try {
            mainDispatcher.cancelLeakedCoroutines()
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

/**
 * Delegating main dispatcher that records every [Job] dispatched through it and cancels the
 * foreign top-level coroutines before `Dispatchers.Main` is reset.
 *
 * Voyager stores a single `SupervisorJob()`-based scope per JVM for models that are built outside
 * the composition (the dependency key is not screen-bound when no `rememberScreenModel` ran), so
 * that scope must stay usable for later tests. Cancelling its live top-level children instead of
 * the scope keeps the fixture reusable while guaranteeing that no coroutine started by this test
 * can still dispatch after `resetMain()` has restored the real platform main dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
private class LeakGuardedMainDispatcher(
    private val delegate: TestDispatcher,
    private val testRootJob: Job?,
) : CoroutineDispatcher(), Delay {

    private val dispatchedJobs = MutableStateFlow<Set<Job>>(emptySet())

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        context[Job]?.let { job ->
            dispatchedJobs.update { jobs -> if (job in jobs) jobs else jobs + job }
        }
        delegate.dispatch(context, block)
    }

    override fun isDispatchNeeded(context: CoroutineContext): Boolean =
        delegate.isDispatchNeeded(context)

    override fun scheduleResumeAfterDelay(
        timeMillis: Long,
        continuation: CancellableContinuation<Unit>,
    ) = delegate.scheduleResumeAfterDelay(timeMillis, continuation)

    override fun invokeOnTimeout(
        timeMillis: Long,
        block: Runnable,
        context: CoroutineContext,
    ): DisposableHandle = delegate.invokeOnTimeout(timeMillis, block, context)

    fun cancelLeakedCoroutines() {
        val leaked = dispatchedJobs.value.filter { job ->
            job.isActive && job.parent === job.rootJob() && job.rootJob() !== testRootJob
        }
        leaked.forEach { it.cancel() }
        dispatchedJobs.value = emptySet()
        check(leaked.none { it.isActive }) { "A leaked test coroutine did not cancel" }
    }
}

private fun Job.rootJob(): Job = generateSequence(this) { it.parent }.last()

internal class EmptyPagingSource<T : Any> : PagingSource<Int, T>() {
    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> =
        LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
}

internal class FakeActivityCenterRepository(
    initial: ActivityCenterSnapshot = ActivityCenterSnapshot(),
) : ActivityCenterRepository {
    val snapshot = MutableStateFlow(initial)

    /** Incremented from the page coroutine, polled by `waitUntil` on the test thread. */
    @Volatile
    var clearCalls = 0

    override fun observe(): Flow<ActivityCenterSnapshot> = snapshot

    override suspend fun clearCompletedActions() {
        clearCalls += 1
    }
}

internal class FakeBookmarkRepository : BookmarkRepository {
    val removed = mutableListOf<String>()
    val added = mutableListOf<Bookmark>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        EmptyPagingSource()

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) {
        removed += id
    }

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}

internal class FakeTagRepository(
    initial: List<Tag> = emptyList(),
) : TagRepository {
    val tags = MutableStateFlow(initial)

    override fun getAllTags(): Flow<List<Tag>> = tags
}

internal class FakeHistoryRepository : HistoryRepository {
    val filters = mutableListOf<String?>()

    override fun getHistory(typeFilter: String?): Flow<PagingData<HistoryItem>> {
        filters += typeFilter
        return flowOf(PagingData.empty())
    }

    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> = flowOf(emptyList())

    override suspend fun addToHistory(item: HistoryItem) = Unit

    override suspend fun clearHistory() = Unit
}

internal class FakeInboxRepository : InboxRepository {
    val markedRead = mutableListOf<Pair<String, Boolean>>()
    val markedAllRead = mutableListOf<InboxFilter>()
    val muted = mutableListOf<Pair<String, Boolean>>()
    val deleted = mutableListOf<String>()
    val summary = MutableStateFlow(InboxSummary())

    override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> =
        flowOf(PagingData.empty())

    override fun observeSummary(): Flow<InboxSummary> = summary

    override fun observeRecent(limit: Int): Flow<List<InboxEvent>> = flowOf(emptyList())

    override suspend fun upsert(event: InboxEvent) = Unit

    override suspend fun markRead(id: String, read: Boolean) {
        markedRead += id to read
    }

    override suspend fun markAllRead(filter: InboxFilter) {
        markedAllRead += filter
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) {
        this.muted += sourceId to muted
    }

    override suspend fun delete(id: String) {
        deleted += id
    }
}

internal class FakeContentLinkRepository(
    var resolution: LinkResolution = LinkResolution.Unsupported("not linked"),
) : ContentLinkRepository {
    override suspend fun resolveUrl(url: String): LinkResolution = resolution

    override suspend fun resolveReference(reference: ContentReference): LinkResolution = resolution
}

internal class FakeOperationsRepository : OperationsRepository {
    val snapshot = MutableStateFlow(OperationsSnapshot())
    val cleared = mutableListOf<String>()
    var export = DiagnosticExport(payload = "{}", generatedAtEpochMillis = 0, sourceCount = 0)

    override fun observe(): Flow<OperationsSnapshot> = snapshot

    override suspend fun clearRefreshDiagnostic(sourceId: String) {
        cleared += sourceId
    }

    override suspend fun exportDiagnostic(): DiagnosticExport = export
}

/** Minimal forum search double: the search adapter only needs keyword suggestions. */
internal class FakeSuggestionSearchRepository(
    var suggestions: Result<List<SearchSuggestion>> = Result.success(emptyList()),
) : ForumSearchRepository {
    val suggestionCalls = mutableListOf<Triple<String, String, Boolean>>()

    override fun searchTopics(sourceId: String, query: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())

    override fun searchComments(sourceId: String, query: String): Flow<PagingData<Comment>> =
        flowOf(PagingData.empty())

    override fun searchChannels(sourceId: String, query: String): Flow<PagingData<Channel>> =
        flowOf(PagingData.empty())

    override fun searchUsers(sourceId: String, query: String): Flow<PagingData<Author>> =
        flowOf(PagingData.empty())

    override fun searchChannelTopics(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
    ): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override suspend fun suggest(
        sourceId: String,
        query: String,
        isForum: Boolean,
    ): Result<List<SearchSuggestion>> {
        suggestionCalls += Triple(sourceId, query, isForum)
        return suggestions
    }
}

/** Fresh-instance product-action executor used by the Activity Center/Operations adapters. */
internal class FakeAppProductActionExecutor : ProductActionExecutor {
    val requests = mutableListOf<ProductActionRequest>()

    var handler: suspend (ProductActionRequest) -> Result<ProductActionResult> = {
        Result.success(ProductActionResult(message = "done"))
    }

    override val runningConflictKeys: StateFlow<Set<String>> = MutableStateFlow(emptySet())

    override suspend fun execute(request: ProductActionRequest): Result<ProductActionResult> {
        requests += request
        return handler(request)
    }
}

internal class FakeAppSourceRepository(
    private val sources: List<Source> = emptyList(),
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

internal class FakeAppWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {
    val session = MutableStateFlow(initial)
    val updates = mutableListOf<WorkspaceSession>()

    override fun observe(): Flow<WorkspaceSession> = session

    override suspend fun get(): WorkspaceSession = session.value

    override suspend fun save(session: WorkspaceSession) {
        this.session.value = session
        updates += session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        val updated = transform(session.value)
        session.value = updated
        updates += updated
    }
}

internal class FakeAppGlobalSearchRepository(
    var results: List<GlobalSearchResult> = emptyList(),
) : GlobalSearchRepository {
    val searches = mutableListOf<Pair<String, Set<GlobalSearchType>>>()

    override suspend fun search(
        query: String,
        types: Set<GlobalSearchType>,
        limitPerType: Long,
    ): GlobalSearchResponse {
        searches += query to types
        return GlobalSearchResponse(
            query = query,
            results = results,
            topicCount = 0,
            commentCount = 0,
            articleCount = 0,
        )
    }
}
