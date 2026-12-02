package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.feed.FeedRefreshReport
import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.FeedRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.usecase.feed.GetTimelineUseCase
import ai.saniou.thread.domain.usecase.feed.RefreshTimelineUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.LoadOlderSocialTimelineUseCase
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal data class TimelineCall(
    val sourceIds: Set<String>?,
    val includeReader: Boolean,
    val socialSourceIds: Set<String>?,
    val includeSocial: Boolean,
)

internal fun testFeedSource(
    id: String,
    name: String = id,
    supportsFeedAggregation: Boolean = true,
): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities = SourceCapabilities(
        supportsFeedAggregation = supportsFeedAggregation,
    )
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used in feed tests"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal fun testSocialSource(
    id: String,
    displayName: String = id,
    baseUrl: String = "https://$id.example.test",
    enabled: Boolean = true,
): SocialSourceDescriptor = SocialSourceDescriptor(
    id = id,
    displayName = displayName,
    baseUrl = baseUrl,
    enabled = enabled,
)

internal fun testSocialPost(
    id: String = "post-1",
    sourceId: String = "social-1",
): SocialPost = SocialPost(
    id = id,
    sourceId = sourceId,
    author = SocialIdentity(id = "author-1", displayName = "Author"),
    body = "Body",
    createdAtEpochMillis = 0,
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

internal class FakeFeedRepository : FeedRepository {

    val timelineCalls = mutableListOf<TimelineCall>()
    val refreshCalls = mutableListOf<TimelineCall>()

    var timelineHandler: (TimelineCall) -> Flow<PagingData<TimelineItem>> =
        { flowOf(PagingData.empty()) }

    var refreshHandler: suspend (TimelineCall) -> FeedRefreshReport = { FeedRefreshReport() }

    override fun getTimelinePaging(
        sourceIds: Set<String>?,
        includeReader: Boolean,
        socialSourceIds: Set<String>?,
        includeSocial: Boolean,
    ): Flow<PagingData<TimelineItem>> {
        val call = TimelineCall(sourceIds, includeReader, socialSourceIds, includeSocial)
        timelineCalls += call
        return timelineHandler(call)
    }

    override suspend fun refreshTimeline(
        sourceIds: Set<String>?,
        includeReader: Boolean,
        socialSourceIds: Set<String>?,
        includeSocial: Boolean,
    ): FeedRefreshReport {
        val call = TimelineCall(sourceIds, includeReader, socialSourceIds, includeSocial)
        refreshCalls += call
        return refreshHandler(call)
    }

    override fun getFeed(sourceId: String, feedType: FeedType): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())
}

internal class FakeSourceRepository : SourceRepository {

    val sources = MutableStateFlow<List<Source>>(emptyList())

    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = sources.value
    override fun observeAvailableSources(): Flow<List<Source>> = sources
    override fun getSource(sourceId: String): Source? =
        sources.value.firstOrNull { it.id == sourceId }
}

internal class FakeSocialRepository : SocialRepository {

    val sources = MutableStateFlow<List<SocialSourceDescriptor>>(emptyList())
    val refreshCalls = mutableListOf<Pair<Set<String>?, CursorDirection>>()
    val interactions = mutableListOf<Triple<SocialPost, SocialInteraction, Boolean>>()

    var refreshReport = SocialRefreshReport()
    var interactHandler: suspend (SocialPost, SocialInteraction, Boolean) -> Result<SocialPost> =
        { post, _, _ -> Result.success(post) }

    override fun observeSources(): Flow<List<SocialSourceDescriptor>> = sources
    override suspend fun getSources(): List<SocialSourceDescriptor> = sources.value

    override fun getTimeline(
        sourceIds: Set<String>?,
        query: String,
    ): Flow<PagingData<SocialPost>> = flowOf(PagingData.empty())

    override suspend fun getCachedPosts(
        sourceIds: Set<String>?,
        limit: Long,
        offset: Long,
    ): List<SocialPost> = emptyList()

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? = null
    override suspend fun upsertSource(source: SocialSourceDescriptor, accessToken: String?) = Unit
    override suspend fun removeSource(sourceId: String) = Unit

    override suspend fun refresh(
        sourceIds: Set<String>?,
        direction: CursorDirection,
    ): SocialRefreshReport {
        refreshCalls += sourceIds to direction
        return refreshReport
    }

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> {
        interactions += Triple(testSocialPost(postId, sourceId), interaction, enabled)
        return interactHandler(testSocialPost(postId, sourceId), interaction, enabled)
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

internal fun testFeedMessages(): FeedMessages = FeedMessages(
    refreshSucceeded = { count -> "refreshed $count" },
    refreshPartial = { success, failure -> "refreshed $success, $failure failed" },
    refreshFailed = { count -> "refresh failed: $count" },
    olderPostsLoaded = { "older loaded" },
    olderPostsFailed = { "older failed" },
    postUpdated = { "post updated" },
)

/**
 * Builds the feed screen state holder from fakes. Both concern holders share one store, so
 * tests observe the screen exactly like the ViewModel does.
 */
internal class FeedHarness(
    val feedRepository: FakeFeedRepository = FakeFeedRepository(),
    val sourceRepository: FakeSourceRepository = FakeSourceRepository(),
    val socialRepository: FakeSocialRepository = FakeSocialRepository(),
    val workspace: FakeWorkspaceSessionRepository = FakeWorkspaceSessionRepository(),
    val coordinator: FakeRefreshCoordinator = FakeRefreshCoordinator(),
) {

    fun create(scope: CoroutineScope): FeedStateHolder {
        val persister = FeedSessionPersister(UpdateWorkspaceSessionUseCase(workspace), scope)
        return FeedStateHolder(
            sources = FeedSourcesDependencies(
                getAvailableSources = GetAvailableSourcesUseCase(sourceRepository),
                observeSocialSources = ObserveSocialSourcesUseCase(socialRepository),
                observeWorkspaceSession = ObserveWorkspaceSessionUseCase(workspace),
                observeRefreshDiagnostics = ObserveRefreshDiagnosticsUseCase(coordinator),
                sessionPersister = persister,
            ),
            timeline = FeedTimelineDependencies(
                getTimeline = GetTimelineUseCase(feedRepository),
                refreshTimeline = RefreshTimelineUseCase(feedRepository),
                loadOlderSocialTimeline = LoadOlderSocialTimelineUseCase(socialRepository),
                interactWithSocialPost = InteractWithSocialPostUseCase(socialRepository),
                sessionPersister = persister,
                messages = testFeedMessages(),
            ),
            scope = scope,
        )
    }
}
