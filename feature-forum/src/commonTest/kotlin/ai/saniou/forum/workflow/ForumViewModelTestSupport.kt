package ai.saniou.forum.workflow

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.ChannelActionRepository
import ai.saniou.thread.domain.repository.FavoriteRepository
import ai.saniou.thread.domain.repository.ForumDetailRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.repository.NoticeRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.ReactionConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.SourceCatalog
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.domain.source.UserRelationConnector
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
import kotlin.reflect.KType

/**
 * Runs a ViewModel adapter test with `Dispatchers.Main` replaced by the test scheduler, because
 * Voyager's `screenModelScope` captures `Dispatchers.Main.immediate` at construction time.
 *
 * Voyager gives models a standalone `SupervisorJob()` and only cancels it when the owning `Screen`
 * is disposed; adapter tests build models directly, so their coroutines would outlive `runTest`.
 * After `resetMain()` the captured `Dispatchers.Main` falls back to the real platform dispatcher,
 * and leftover model coroutines keep dispatching on the AWT event thread while the next test calls
 * `setMain()`. `TestMainDispatcher` rejects that overlap (poisoning the next `setMain`/`resetMain`)
 * with "Dispatchers.Main is used concurrently with setting it".
 * [LeakGuardedMainDispatcher] cancels the coroutines started by the test on foreign scopes before
 * Main is reset, so teardown is part of the shared fixture instead of each test's responsibility.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runForumViewModelTest(body: suspend TestScope.() -> Unit) = runTest {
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

/** A [Source] with explicit capabilities, used to drive the adapter's capability seam. */internal fun viewModelSource(
    id: String = "tieba",
    name: String = "Tieba",
    capabilities: SourceCapabilities = SourceCapabilities(),
): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = capabilities
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used in adapter tests"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeViewModelSourceRepository(
    private val sources: List<Source> = listOf(viewModelSource()),
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<ai.saniou.thread.domain.model.feed.AggregatedFeedPage> =
        Result.failure(UnsupportedOperationException("adapter tests do not aggregate feeds"))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

internal class FakeSettingsRepository : SettingsRepository {
    val values = mutableMapOf<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        values[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(values[key] as T?)
}

internal class FakeFavoriteRepository : FavoriteRepository {
    private val favorites = mutableMapOf<String, MutableStateFlow<List<Channel>>>()
    val toggles = mutableListOf<Pair<String, Channel>>()

    fun favoritesFor(sourceId: String): MutableStateFlow<List<Channel>> =
        favorites.getOrPut(sourceId) { MutableStateFlow(emptyList()) }

    override fun getFavoriteChannels(sourceId: String): Flow<List<Channel>> =
        favoritesFor(sourceId)

    override suspend fun toggleFavorite(sourceId: String, channel: Channel) {
        toggles += sourceId to channel
        val current = favoritesFor(sourceId).value
        favoritesFor(sourceId).value =
            if (current.any { it.id == channel.id }) {
                current.filterNot { it.id == channel.id }
            } else {
                current + channel
            }
    }

    override fun isFavorite(sourceId: String, channel: String): Flow<Boolean> =
        flowOf(favoritesFor(sourceId).value.any { it.id == channel })
}

internal class FakeNoticeRepository : NoticeRepository {
    val latest = MutableStateFlow<Notice?>(null)
    var fetches = 0
    val markedRead = mutableListOf<String>()

    override suspend fun getLatestNotice(): Flow<Notice?> = latest

    override suspend fun fetchAndCacheNotice() {
        fetches += 1
    }

    override suspend fun markAsRead(id: String) {
        markedRead += id
    }
}

internal class FakeChannelActionRepository(
    var signMessage: String = "signed",
    var favoritesMessage: String = "signed favorites",
    var rules: ForumRuleDetail = ForumRuleDetail(channelId = "c1", title = "Rules"),
) : ChannelActionRepository {
    val signCalls = mutableListOf<Pair<String, Channel>>()
    val favoriteSignCalls = mutableListOf<String>()
    val ruleCalls = mutableListOf<Pair<String, String>>()

    override suspend fun signChannel(sourceId: String, channel: Channel): String {
        signCalls += sourceId to channel
        return signMessage
    }

    override suspend fun signFavoriteChannels(sourceId: String): String {
        favoriteSignCalls += sourceId
        return favoritesMessage
    }

    override suspend fun getForumRules(sourceId: String, channelId: String): ForumRuleDetail {
        ruleCalls += sourceId to channelId
        return rules
    }
}

internal class FakeForumDetailRepository(
    var result: Result<ForumDetail> = Result.success(
        ForumDetail(channelId = "c1", forumName = "Forum"),
    ),
) : ForumDetailRepository {
    val calls = mutableListOf<Pair<String, String>>()

    override suspend fun getForumDetail(sourceId: String, channelId: String): Result<ForumDetail> {
        calls += sourceId to channelId
        return result
    }
}

internal class FakeTopicHubRepository(
    var result: Result<TopicHub> = Result.success(TopicHub(id = "hub-1", name = "Hub")),
) : TopicHubRepository {
    val calls = mutableListOf<Triple<String, String, String>>()

    override suspend fun getTopicHub(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<TopicHub> {
        calls += Triple(sourceId, topicId, topicName)
        return result
    }
}

/**
 * Source catalog double for the SourceManager/Post adapters. Only the members the ViewModels
 * reach are stateful; connectors are intentionally absent so routing stays source-driven.
 */
internal class FakeSourceCatalog(
    initialDescriptors: List<SourceDescriptor> = emptyList(),
    sources: List<Source> = emptyList(),
) : SourceCatalog {
    private val mutableDescriptors = MutableStateFlow(initialDescriptors)
    val upserts = mutableListOf<SourceDescriptor>()
    val enabledCalls = mutableListOf<Pair<String, Boolean>>()
    val removals = mutableListOf<String>()

    override val descriptors: StateFlow<List<SourceDescriptor>> = mutableDescriptors
    override val availableSources: StateFlow<List<Source>> = MutableStateFlow(sources)

    override fun supports(type: SourceType): Boolean = true

    override suspend fun upsert(descriptor: SourceDescriptor) {
        upserts += descriptor
        mutableDescriptors.value =
            mutableDescriptors.value.filterNot { it.id == descriptor.id } + descriptor
    }

    override suspend fun setEnabled(sourceId: String, enabled: Boolean) {
        enabledCalls += sourceId to enabled
    }

    override suspend fun remove(sourceId: String) {
        removals += sourceId
    }

    override fun source(sourceId: String): Source? = availableSources.value.firstOrNull { it.id == sourceId }

    override fun search(sourceId: String): ForumSearchConnector? = null
    override fun userContent(sourceId: String): UserContentConnector? = null
    override fun posting(sourceId: String): PostingConnector? = null
    override fun login(sourceId: String): LoginConnector? = null
    override fun subComments(sourceId: String): SubCommentConnector? = null
    override fun reactions(sourceId: String): ReactionConnector? = null
    override fun userRelation(sourceId: String): UserRelationConnector? = null
    override fun forumDetail(sourceId: String): ForumDetailConnector? = null
    override fun topicHub(sourceId: String): TopicHubConnector? = null
    override fun report(sourceId: String): ReportConnector? = null
}

internal class FakeRefreshCoordinator(
    initial: Map<String, RefreshTaskState> = emptyMap(),
) : RefreshCoordinator {
    override val states: StateFlow<Map<String, RefreshTaskState>> = MutableStateFlow(initial)

    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> = operation()

    override fun clear(key: String) = Unit
}
