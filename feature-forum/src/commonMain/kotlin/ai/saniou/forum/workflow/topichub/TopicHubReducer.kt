package ai.saniou.forum.workflow.topichub

import ai.saniou.thread.domain.model.forum.TopicHub

/** Everything that can happen to the topic hub, including async completions. */
sealed interface TopicHubAction {
    data object LoadStarted : TopicHubAction
    data object LoadSkippedUnsupported : TopicHubAction
    data class Loaded(val hub: TopicHub) : TopicHubAction
    data class LoadFailed(val message: String) : TopicHubAction
}

/**
 * Pure, synchronous transitions for the topic hub. A hub name that is blank keeps the
 * route-provided topic name, matching the previous ViewModel.
 */
object TopicHubReducer {
    fun reduce(state: TopicHubUiState, action: TopicHubAction): TopicHubUiState = when (action) {
        TopicHubAction.LoadStarted -> state.copy(
            isLoading = true,
            errorMessage = null,
        )

        TopicHubAction.LoadSkippedUnsupported -> state.copy(
            isLoading = false,
            errorMessage = null,
        )

        is TopicHubAction.Loaded -> state.copy(
            isLoading = false,
            hub = action.hub,
            topicName = action.hub.name.ifBlank { state.topicName },
            errorMessage = null,
        )

        is TopicHubAction.LoadFailed -> state.copy(
            isLoading = false,
            errorMessage = action.message,
        )
    }
}
