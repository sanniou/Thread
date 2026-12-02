package ai.saniou.forum.workflow.home

import ai.saniou.forum.workflow.home.ChannelContract.Event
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
import ai.saniou.forum.initializer.AppInitializer
import ai.saniou.thread.domain.repository.SettingsRepository
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager adapter: keeps the DI-facing constructor and delegates everything to
 * [ChannelStateHolder]. No debounce, repository call or state decision lives here.
 */
class ChannelViewModel(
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
) : ScreenModel {

    private val holder = ChannelStateHolder(
        dependencies = channelDependencies(
            getChannelsUseCase = getChannelsUseCase,
            getFavoriteChannelsUseCase = getFavoriteChannelsUseCase,
            toggleFavoriteUseCase = toggleFavoriteUseCase,
            appInitializer = appInitializer,
            getNoticeUseCase = getNoticeUseCase,
            markNoticeAsReadUseCase = markNoticeAsReadUseCase,
            settingsRepository = settingsRepository,
            getAvailableSourcesUseCase = getAvailableSourcesUseCase,
            fetchChannelsUseCase = fetchChannelsUseCase,
            getLastOpenedChannelUseCase = getLastOpenedChannelUseCase,
            getRecentChannelsUseCase = getRecentChannelsUseCase,
            saveLastOpenedChannelUseCase = saveLastOpenedChannelUseCase,
            observeRefreshDiagnosticsUseCase = observeRefreshDiagnosticsUseCase,
            observeWorkspaceSessionUseCase = observeWorkspaceSessionUseCase,
            updateWorkspaceSessionUseCase = updateWorkspaceSessionUseCase,
            signFavoriteChannelsUseCase = signFavoriteChannelsUseCase,
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<ChannelUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)
}