package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.usecase.feed.GetTimelineUseCase
import ai.saniou.thread.domain.usecase.feed.RefreshTimelineUseCase
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.LoadOlderSocialTimelineUseCase
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.paging.PagingData
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Voyager lifecycle/scope adapter.
 *
 * Constructor parameters are unchanged so the existing Kodein factory keeps resolving this
 * ViewModel; all behavior lives in [FeedStateHolder] and its two concern holders.
 */
class FeedViewModel(
    private val getTimeline: GetTimelineUseCase,
    private val refreshTimeline: RefreshTimelineUseCase,
    getAvailableSources: GetAvailableSourcesUseCase,
    observeSocialSources: ObserveSocialSourcesUseCase,
    private val interactWithSocialPost: InteractWithSocialPostUseCase,
    private val loadOlderSocialTimeline: LoadOlderSocialTimelineUseCase,
    observeRefreshDiagnostics: ObserveRefreshDiagnosticsUseCase,
    observeWorkspaceSession: ObserveWorkspaceSessionUseCase,
    private val updateWorkspaceSession: UpdateWorkspaceSessionUseCase,
) : ScreenModel {

    private val sessionPersister = FeedSessionPersister(updateWorkspaceSession, screenModelScope)

    private val holder = FeedStateHolder(
        sources = FeedSourcesDependencies(
            getAvailableSources = getAvailableSources,
            observeSocialSources = observeSocialSources,
            observeWorkspaceSession = observeWorkspaceSession,
            observeRefreshDiagnostics = observeRefreshDiagnostics,
            sessionPersister = sessionPersister,
        ),
        timeline = FeedTimelineDependencies(
            getTimeline = getTimeline,
            refreshTimeline = refreshTimeline,
            loadOlderSocialTimeline = loadOlderSocialTimeline,
            interactWithSocialPost = interactWithSocialPost,
            sessionPersister = sessionPersister,
            messages = feedMessages(),
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<FeedUiState> = holder.state

    /** Stable paging flow consumed by the timeline. */
    val timeline: Flow<PagingData<TimelineItem>> = holder.timeline

    /** One-shot effects consumed by the screen (paging refresh). */
    val effect: Flow<FeedContract.Effect> = holder.effects

    fun onEvent(event: FeedContract.Event) = holder.onEvent(event)
}
