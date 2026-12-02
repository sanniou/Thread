package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.usecase.feed.GetTimelineUseCase
import ai.saniou.thread.domain.usecase.feed.RefreshTimelineUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.LoadOlderSocialTimelineUseCase
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Localized copy for refresh/interaction results; production resolves compose resources. */
data class FeedMessages(
    val refreshSucceeded: suspend (successCount: Int) -> String,
    val refreshPartial: suspend (successCount: Int, failureCount: Int) -> String,
    val refreshFailed: suspend (failureCount: Int) -> String,
    val olderPostsLoaded: suspend () -> String,
    val olderPostsFailed: suspend () -> String,
    val postUpdated: suspend () -> String,
)

/** The narrow dependency set of the feed's timeline slice. */
data class FeedTimelineDependencies(
    val getTimeline: GetTimelineUseCase,
    val refreshTimeline: RefreshTimelineUseCase,
    val loadOlderSocialTimeline: LoadOlderSocialTimelineUseCase,
    val interactWithSocialPost: InteractWithSocialPostUseCase,
    val sessionPersister: FeedSessionPersister,
    val messages: FeedMessages,
)

/**
 * Owns the unified timeline: paging, refresh, "load older social", social interactions,
 * refresh diagnostics messaging and list-anchor persistence.
 *
 * The pager is one stable flow built from the shared state selection; it is installed into
 * [FeedUiState.timeline] once and the UI calls `refresh()` on the same `LazyPagingItems`, so
 * [FeedContract.Effect.RefreshPaging] is delivered as a buffered channel effect instead of
 * being modeled as state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedTimelineStateHolder(
    private val dependencies: FeedTimelineDependencies,
    private val scope: CoroutineScope,
    private val store: FeedStateStore,
) {

    private data class TimelineSelection(
        val forumSourceIds: Set<String>,
        val includeReader: Boolean,
        val socialSourceIds: Set<String>,
        val includeSocial: Boolean,
    )

    private val _effects = Channel<FeedContract.Effect>(Channel.BUFFERED)

    /** One-shot UI effects; the screen consumes each item once. */
    val effects: Flow<FeedContract.Effect> = _effects.receiveAsFlow()

    private val timeline: Flow<PagingData<TimelineItem>> = store.state
        .map {
            TimelineSelection(
                forumSourceIds = it.selectedSourceIds,
                includeReader = it.includeReader,
                socialSourceIds = it.selectedSocialSourceIds,
                includeSocial = it.includeSocial,
            )
        }
        .distinctUntilChanged()
        .flatMapLatest { selection ->
            dependencies.getTimeline(
                sourceIds = selection.forumSourceIds,
                includeReader = selection.includeReader,
                socialSourceIds = selection.socialSourceIds,
                includeSocial = selection.includeSocial,
            )
        }
        .cachedIn(scope)

    init {
        // The flow is created once and installed into the single state object; selection edits
        // swap the pager inside it, so the screen keeps one LazyPagingItems instance.
        store.dispatch(FeedAction.TimelinePagingChanged(timeline))
    }

    fun onEvent(event: FeedContract.Event) {
        when (event) {
            FeedContract.Event.Refresh -> refresh()
            FeedContract.Event.LoadOlderSocial -> loadOlderSocial()
            is FeedContract.Event.InteractSocial -> interactSocial(event)

            is FeedContract.Event.ListPositionChanged -> {
                store.dispatch(
                    FeedAction.ListAnchorChanged(
                        ListAnchor(event.contextKey, event.index, event.offset),
                    ),
                )
                persistSelection()
            }

            FeedContract.Event.MessageShown -> store.dispatch(FeedAction.MessageConsumed)

            // Owned by FeedSourcesStateHolder.
            else -> Unit
        }
    }

    private fun refresh() {
        if (store.state.value.isRefreshing) return
        scope.launch {
            store.dispatch(FeedAction.RefreshStarted)
            val current = store.state.value
            val report = dependencies.refreshTimeline(
                sourceIds = current.selectedSourceIds,
                includeReader = current.includeReader,
                socialSourceIds = current.selectedSocialSourceIds,
                includeSocial = current.includeSocial,
            )
            val failureCount = report.sourceFailures.size +
                report.readerFailures.size +
                report.socialFailures.size
            val successCount = report.refreshedSourceIds.size +
                report.refreshedReaderSourceIds.size +
                report.refreshedSocialSourceIds.size
            val message = when {
                report.isSuccess -> dependencies.messages.refreshSucceeded(successCount)
                report.hasAnySuccess ->
                    dependencies.messages.refreshPartial(successCount, failureCount)

                else -> dependencies.messages.refreshFailed(failureCount)
            }
            store.dispatch(FeedAction.RefreshFinished(message))
            _effects.send(FeedContract.Effect.RefreshPaging)
        }
    }

    private fun loadOlderSocial() {
        val current = store.state.value
        if (current.isRefreshing || !current.includeSocial || current.selectedSocialSourceIds.isEmpty()) {
            return
        }
        scope.launch {
            store.dispatch(FeedAction.OlderPostsStarted)
            val report = dependencies.loadOlderSocialTimeline(current.selectedSocialSourceIds)
            store.dispatch(
                FeedAction.OlderPostsFinished(
                    message = if (report.isSuccess) {
                        dependencies.messages.olderPostsLoaded()
                    } else {
                        dependencies.messages.olderPostsFailed()
                    },
                ),
            )
            _effects.send(FeedContract.Effect.RefreshPaging)
        }
    }

    private fun interactSocial(event: FeedContract.Event.InteractSocial) {
        scope.launch {
            val result = dependencies.interactWithSocialPost(
                post = event.post,
                interaction = event.interaction,
                enabled = event.enabled,
            )
            store.dispatch(
                FeedAction.MessageChanged(
                    result.exceptionOrNull()?.message ?: dependencies.messages.postUpdated(),
                ),
            )
            if (result.isSuccess) {
                _effects.send(FeedContract.Effect.RefreshPaging)
            }
        }
    }

    private fun persistSelection() {
        val current = store.state.value
        dependencies.sessionPersister.persist(
            selectedSourceIds = current.selectedSourceIds,
            includeReader = current.includeReader,
            selectedSocialSourceIds = current.selectedSocialSourceIds,
            includeSocial = current.includeSocial,
            listAnchor = current.listAnchor,
        )
    }
}
