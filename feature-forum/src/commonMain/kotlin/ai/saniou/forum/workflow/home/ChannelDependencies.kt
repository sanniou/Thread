package ai.saniou.forum.workflow.home

import ai.saniou.forum.initializer.AppInitializer
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.usecase.channel.FetchChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetFavoriteChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetLastOpenedChannelUseCase
import ai.saniou.thread.domain.usecase.channel.GetRecentChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.SaveLastOpenedChannelUseCase
import ai.saniou.thread.domain.usecase.channel.SignFavoriteChannelsUseCase
import ai.saniou.thread.domain.usecase.notice.GetNoticeUseCase
import ai.saniou.thread.domain.usecase.notice.MarkNoticeAsReadUseCase
import ai.saniou.thread.domain.usecase.post.ToggleFavoriteUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock

/** Localized labels the catalog groups need; resolved once by the composition root adapter. */
data class ChannelGroupLabels(
    val favorites: String,
    val recent: String,
)

/** Source availability, source preference and initialization status. */
interface ChannelSources {
    fun available(): Flow<List<Source>>
    fun isInitialized(source: Source): Flow<Boolean>
    suspend fun currentSourceId(): String?
    suspend fun saveCurrentSourceId(sourceId: String)
}

/** Catalog data for the drawer: forum tree, favorites, recents, refresh and diagnostics. */
interface ChannelCatalog {
    fun channels(sourceId: String): Flow<List<Channel>>
    fun favorites(sourceId: String): Flow<List<Channel>>
    fun recent(sourceId: String): Flow<List<Channel>>
    suspend fun refresh(sourceId: String): Result<Unit>
    suspend fun lastOpenedChannel(): Channel?
    fun refreshFailures(): Flow<Map<String, RefreshTaskState>>
}

/** Workspace persistence for the selected forum, expanded group and list anchor. */
interface ChannelWorkspace {
    fun observe(): Flow<WorkspaceSession>
    suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession)
    suspend fun saveLastOpenedChannel(channel: Channel?)
}

/** Notice banner data and read acknowledgement. */
interface ChannelNotice {
    suspend fun observe(): Flow<Notice?>
    suspend fun markRead(noticeId: String)
}

/** Favorite toggle and one-tap favorite sign-in. */
interface ChannelFavoriteActions {
    suspend fun toggleFavorite(sourceId: String, channel: Channel)
    suspend fun signFavorites(sourceId: String): String
}

/** Localized copy used by Channel state holders. Kept as a port so holders stay JVM-testable. */
interface ChannelText {
    suspend fun groupLabels(): ChannelGroupLabels
    suspend fun favoriteAdded(channelName: String): String
    suspend fun favoriteRemoved(channelName: String): String
    suspend fun signFailed(error: String): String
}

/** The complete narrow dependency set of the Channel screen, built by the composition root. */
data class ChannelDependencies(
    val sources: ChannelSources,
    val catalog: ChannelCatalog,
    val initialize: suspend () -> Unit,
    val workspace: ChannelWorkspace,
    val notice: ChannelNotice,
    val favorites: ChannelFavoriteActions,
    val text: ChannelText,
    /** Epoch-millis clock; the composition root supplies it so timestamps stay deterministic. */
    val clock: () -> Long,
)

/**
 * Adapts the existing concrete use cases to the narrow ports above. The ViewModel only calls
 * this function, so it stays a thin adapter without changing its DI-facing constructor.
 */
fun channelDependencies(
    getChannelsUseCase: GetChannelsUseCase,
    getFavoriteChannelsUseCase: GetFavoriteChannelsUseCase,
    toggleFavoriteUseCase: ToggleFavoriteUseCase,
    appInitializer: AppInitializer,
    getNoticeUseCase: GetNoticeUseCase,
    markNoticeAsReadUseCase: MarkNoticeAsReadUseCase,
    settingsRepository: SettingsRepository,
    getAvailableSourcesUseCase: GetAvailableSourcesUseCase,
    fetchChannelsUseCase: FetchChannelsUseCase,
    getLastOpenedChannelUseCase: GetLastOpenedChannelUseCase,
    getRecentChannelsUseCase: GetRecentChannelsUseCase,
    saveLastOpenedChannelUseCase: SaveLastOpenedChannelUseCase,
    observeRefreshDiagnosticsUseCase: ObserveRefreshDiagnosticsUseCase,
    observeWorkspaceSessionUseCase: ObserveWorkspaceSessionUseCase,
    updateWorkspaceSessionUseCase: UpdateWorkspaceSessionUseCase,
    signFavoriteChannelsUseCase: SignFavoriteChannelsUseCase,
): ChannelDependencies = ChannelDependencies(
    sources = object : ChannelSources {
        override fun available(): Flow<List<Source>> = getAvailableSourcesUseCase()

        override fun isInitialized(source: Source): Flow<Boolean> = source.isInitialized

        override suspend fun currentSourceId(): String? =
            settingsRepository.getValue<String>("current_source_id")

        override suspend fun saveCurrentSourceId(sourceId: String) {
            settingsRepository.saveValue("current_source_id", sourceId)
        }
    },
    catalog = object : ChannelCatalog {
        override fun channels(sourceId: String): Flow<List<Channel>> =
            getChannelsUseCase(sourceId)

        override fun favorites(sourceId: String): Flow<List<Channel>> =
            getFavoriteChannelsUseCase(sourceId)

        override fun recent(sourceId: String): Flow<List<Channel>> =
            getRecentChannelsUseCase(sourceId)

        override suspend fun refresh(sourceId: String): Result<Unit> =
            fetchChannelsUseCase(sourceId)

        override suspend fun lastOpenedChannel(): Channel? = getLastOpenedChannelUseCase()

        override fun refreshFailures(): Flow<Map<String, RefreshTaskState>> =
            observeRefreshDiagnosticsUseCase()
    },
    initialize = { appInitializer.initialize() },
    workspace = object : ChannelWorkspace {
        override fun observe(): Flow<WorkspaceSession> = observeWorkspaceSessionUseCase()

        override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
            updateWorkspaceSessionUseCase(transform)
        }

        override suspend fun saveLastOpenedChannel(channel: Channel?) {
            saveLastOpenedChannelUseCase(channel)
        }
    },
    notice = object : ChannelNotice {
        override suspend fun observe(): Flow<Notice?> = getNoticeUseCase()

        override suspend fun markRead(noticeId: String) {
            markNoticeAsReadUseCase(noticeId)
        }
    },
    favorites = object : ChannelFavoriteActions {
        override suspend fun toggleFavorite(sourceId: String, channel: Channel) {
            toggleFavoriteUseCase(sourceId, channel)
        }

        override suspend fun signFavorites(sourceId: String): String =
            signFavoriteChannelsUseCase(sourceId)
    },
    text = DefaultChannelText,
    clock = { Clock.System.now().toEpochMilliseconds() },
)