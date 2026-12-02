package ai.saniou.forum.workflow.topichub

import ai.saniou.thread.domain.model.forum.Channel

/**
 * Topic aggregation hub (话题聚合) state and events.
 *
 * The hub is read-only: name/description/metrics plus aggregated threads. Each
 * thread keeps the normal TopicDetail navigation.
 *
 * State model: [TopicHubUiState]. Transitions: [TopicHubReducer].
 */
interface TopicHubContract {
    /** Compatibility alias: the screen state is [TopicHubUiState]. */
    typealias State = TopicHubUiState

    sealed interface Event {
        data object Retry : Event
        data class OpenThread(val topicId: String) : Event
        data class OpenChannel(val channel: Channel) : Event
    }

    sealed interface Effect {
        data class NavigateToThread(val topicId: String) : Effect
        data class NavigateToChannel(val channel: Channel) : Effect
    }
}
