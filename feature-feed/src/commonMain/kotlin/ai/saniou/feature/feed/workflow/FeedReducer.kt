package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.workspace.FeedWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshStatus
import ai.saniou.thread.domain.refresh.RefreshTaskState
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the unified feed, including async completions. */
sealed interface FeedAction {

    /**
     * Available forum/social sources plus the restored workspace selection. The reducer
     * reconciles the current selection against what is actually available.
     */
    data class SourcesLoaded(
        val sources: List<FeedContract.SourceOption>,
        val socialSources: List<FeedContract.SocialSourceOption>,
        val restored: FeedWorkspaceState,
    ) : FeedAction

    /** Raw refresh diagnostics map; the reducer keeps failed forum/reader tasks. */
    data class RefreshDiagnosticsChanged(val tasks: Map<String, RefreshTaskState>) : FeedAction

    data class SourceToggled(val sourceId: String) : FeedAction
    data object ReaderInclusionToggled : FeedAction
    data class SocialSourceToggled(val sourceId: String) : FeedAction
    data object SocialInclusionToggled : FeedAction
    data object AllSocialSourcesSelected : FeedAction
    data object SocialSourcesCleared : FeedAction
    data object AllSourcesSelected : FeedAction
    data object ForumSourcesCleared : FeedAction

    data class ListAnchorChanged(val anchor: ListAnchor) : FeedAction

    /**
     * Installs the timeline paging flow. Dispatched by the holder with a flow it built; the
     * reducer only copies it into state and never collects or launches anything.
     */
    data class TimelinePagingChanged(
        val timeline: Flow<PagingData<TimelineItem>>,
    ) : FeedAction

    data object RefreshStarted : FeedAction
    data class RefreshFinished(val message: String) : FeedAction
    data object OlderPostsStarted : FeedAction
    data class OlderPostsFinished(val message: String) : FeedAction

    data class MessageChanged(val message: String) : FeedAction
    data object MessageConsumed : FeedAction
}

/**
 * Pure, synchronous state transitions for the unified feed.
 *
 * No coroutines, repositories or Compose here: given the same state and action the result is
 * always identical. Refresh guards ("already refreshing") stay in the holder because they
 * decide whether a side effect may start at all.
 */
object FeedReducer {

    fun reduce(state: FeedUiState, action: FeedAction): FeedUiState = when (action) {
        is FeedAction.SourcesLoaded -> {
            val availableIds = action.sources.mapTo(mutableSetOf()) { it.id }
            val availableSocialIds = action.socialSources.mapTo(mutableSetOf()) { it.id }
            val selected = when {
                // An explicit persisted choice wins, but only for sources that still exist.
                action.restored.hasExplicitSourceSelection ->
                    action.restored.selectedSourceIds.intersect(availableIds)

                // First load without a persisted choice: select every available source.
                state.sources.isEmpty() -> availableIds
                else -> state.selectedSourceIds.intersect(availableIds)
            }
            val selectedSocial = when {
                action.restored.hasExplicitSocialSourceSelection ->
                    action.restored.selectedSocialSourceIds.intersect(availableSocialIds)

                state.socialSources.isEmpty() -> availableSocialIds
                else -> state.selectedSocialSourceIds.intersect(availableSocialIds)
            }
            state.copy(
                sources = action.sources,
                selectedSourceIds = selected,
                includeReader = action.restored.includeReader,
                socialSources = action.socialSources,
                selectedSocialSourceIds = selectedSocial,
                includeSocial = action.restored.includeSocial,
                listAnchor = action.restored.listAnchor,
            )
        }

        is FeedAction.RefreshDiagnosticsChanged -> state.copy(
            refreshFailures = action.tasks.values
                .filter { task ->
                    task.status == RefreshStatus.FAILED &&
                        (task.key.startsWith(FORUM_TASK_PREFIX) || task.key.startsWith(READER_TASK_PREFIX))
                }
                .sortedByDescending { it.finishedAtEpochMillis },
        )

        is FeedAction.SourceToggled -> state.copy(
            selectedSourceIds = state.selectedSourceIds.toggled(action.sourceId),
        )

        FeedAction.ReaderInclusionToggled -> state.copy(includeReader = !state.includeReader)

        is FeedAction.SocialSourceToggled -> state.copy(
            selectedSocialSourceIds = state.selectedSocialSourceIds.toggled(action.sourceId),
        )

        FeedAction.SocialInclusionToggled -> state.copy(includeSocial = !state.includeSocial)

        FeedAction.AllSocialSourcesSelected -> state.copy(
            selectedSocialSourceIds = state.socialSources.mapTo(mutableSetOf()) { it.id },
        )

        FeedAction.SocialSourcesCleared -> state.copy(selectedSocialSourceIds = emptySet())

        FeedAction.AllSourcesSelected -> state.copy(
            selectedSourceIds = state.sources.mapTo(mutableSetOf()) { it.id },
        )

        FeedAction.ForumSourcesCleared -> state.copy(selectedSourceIds = emptySet())

        is FeedAction.ListAnchorChanged -> state.copy(listAnchor = action.anchor)

        is FeedAction.TimelinePagingChanged -> state.copy(timeline = action.timeline)

        FeedAction.RefreshStarted, FeedAction.OlderPostsStarted -> state.copy(
            isRefreshing = true,
            message = null,
        )

        is FeedAction.RefreshFinished -> state.copy(
            isRefreshing = false,
            message = action.message,
        )

        is FeedAction.OlderPostsFinished -> state.copy(
            isRefreshing = false,
            message = action.message,
        )

        is FeedAction.MessageChanged -> state.copy(message = action.message)
        FeedAction.MessageConsumed -> state.copy(message = null)
    }

    private fun Set<String>.toggled(id: String): Set<String> =
        toMutableSet().apply { if (!add(id)) remove(id) }

    private const val FORUM_TASK_PREFIX = "forum:"
    private const val READER_TASK_PREFIX = "reader:"
}
