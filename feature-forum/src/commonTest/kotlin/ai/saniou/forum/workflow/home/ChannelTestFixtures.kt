package ai.saniou.forum.workflow.home

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

internal const val TEST_SOURCE = "tieba"

internal fun testChannel(
    id: String = "c1",
    name: String = "Channel $id",
    groupId: String = "g1",
    groupName: String = "Group 1",
    sourceId: String = TEST_SOURCE,
): Channel = Channel(
    id = id,
    name = name,
    displayName = name,
    description = "",
    descriptionText = null,
    groupId = groupId,
    groupName = groupName,
    sourceName = sourceId,
    sort = null,
    topicCount = null,
    postCount = null,
    autoDelete = null,
    sourceId = sourceId,
)

@OptIn(ExperimentalTime::class)
internal fun testNotice(id: String = "notice-1"): Notice = Notice(
    id = id,
    content = "content",
    date = Clock.System.now(),
    enable = true,
    isRead = false,
)

internal fun testRefreshTask(
    key: String,
    status: ai.saniou.thread.domain.refresh.RefreshStatus =
        ai.saniou.thread.domain.refresh.RefreshStatus.FAILED,
    label: String = key,
): RefreshTaskState = RefreshTaskState(
    key = key,
    label = label,
    status = status,
    attempt = 1,
    startedAtEpochMillis = 1L,
)

internal fun testSource(id: String = TEST_SOURCE): Source = object : Source {
    override val id: String = id
    override val name: String = "Source $id"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities()
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")
    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(
        threadId: String,
        page: Int,
    ): Result<ai.saniou.thread.domain.model.forum.Topic> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeChannelSources : ChannelSources {
    val available = MutableStateFlow<List<Source>>(emptyList())
    val initialized = MutableStateFlow(true)
    var storedSourceId: String? = null
    val savedSourceIds = mutableListOf<String>()

    override fun available(): Flow<List<Source>> = available

    override fun isInitialized(source: Source): Flow<Boolean> = initialized

    override suspend fun currentSourceId(): String? = storedSourceId

    override suspend fun saveCurrentSourceId(sourceId: String) {
        savedSourceIds += sourceId
        storedSourceId = sourceId
    }
}

internal class FakeChannelCatalog : ChannelCatalog {
    val channelFlows = mutableMapOf<String, MutableSharedFlow<List<Channel>>>()
    val favoriteFlows = mutableMapOf<String, MutableSharedFlow<List<Channel>>>()
    val recentFlows = mutableMapOf<String, MutableSharedFlow<List<Channel>>>()
    val refreshes = mutableListOf<String>()
    var refreshHandler: suspend (String) -> Result<Unit> = { Result.success(Unit) }
    var lastOpened: Channel? = null
    val refreshFailures = MutableStateFlow<Map<String, RefreshTaskState>>(emptyMap())

    fun channelsFor(sourceId: String): MutableSharedFlow<List<Channel>> =
        channelFlows.getOrPut(sourceId) { MutableSharedFlow(replay = 1) }

    fun favoritesFor(sourceId: String): MutableSharedFlow<List<Channel>> =
        favoriteFlows.getOrPut(sourceId) { MutableSharedFlow(replay = 1) }

    fun recentFor(sourceId: String): MutableSharedFlow<List<Channel>> =
        recentFlows.getOrPut(sourceId) { MutableSharedFlow(replay = 1) }

    override fun channels(sourceId: String): Flow<List<Channel>> = channelsFor(sourceId)

    override fun favorites(sourceId: String): Flow<List<Channel>> = favoritesFor(sourceId)

    override fun recent(sourceId: String): Flow<List<Channel>> = recentFor(sourceId)

    override suspend fun refresh(sourceId: String): Result<Unit> {
        refreshes += sourceId
        return refreshHandler(sourceId)
    }

    override suspend fun lastOpenedChannel(): Channel? = lastOpened

    override fun refreshFailures(): Flow<Map<String, RefreshTaskState>> = refreshFailures
}

/** Fixed epoch millis so persisted workspace timestamps are deterministic. */
internal const val CHANNEL_NOW = 1_700_000_111_222L

internal class FakeChannelWorkspace(
    initial: WorkspaceSession = WorkspaceSession(),
) : ChannelWorkspace {
    private val session = MutableStateFlow(initial)
    val updates = mutableListOf<WorkspaceSession>()
    val lastOpenedSaved = mutableListOf<Channel?>()

    override fun observe(): Flow<WorkspaceSession> = session

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        val updated = transform(session.value)
        session.value = updated
        updates += updated
    }

    override suspend fun saveLastOpenedChannel(channel: Channel?) {
        lastOpenedSaved += channel
    }
}

internal class FakeChannelNotice : ChannelNotice {
    val notices = MutableStateFlow<Notice?>(null)
    val markedRead = mutableListOf<String>()

    override suspend fun observe(): Flow<Notice?> = notices

    override suspend fun markRead(noticeId: String) {
        markedRead += noticeId
    }
}

internal class FakeChannelFavoriteActions : ChannelFavoriteActions {
    val toggles = mutableListOf<Pair<String, Channel>>()
    val signedSourceIds = mutableListOf<String>()
    var signResult: Result<String> = Result.success("Signed in")

    override suspend fun toggleFavorite(sourceId: String, channel: Channel) {
        toggles += sourceId to channel
    }

    override suspend fun signFavorites(sourceId: String): String {
        signedSourceIds += sourceId
        return signResult.getOrThrow()
    }
}

internal class FakeChannelText : ChannelText {
    val labels = ChannelGroupLabels(favorites = "Favorites", recent = "Recent")

    override suspend fun groupLabels(): ChannelGroupLabels = labels

    override suspend fun favoriteAdded(channelName: String): String = "added:$channelName"

    override suspend fun favoriteRemoved(channelName: String): String = "removed:$channelName"

    override suspend fun signFailed(error: String): String = "failed:$error"
}