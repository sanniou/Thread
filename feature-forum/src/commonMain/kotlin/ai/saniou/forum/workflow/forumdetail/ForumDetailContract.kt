package ai.saniou.forum.workflow.forumdetail

/**
 * Read-only forum profile (吧资料). No sign/bawu/admin actions live here; those stay
 * on the forum list surface.
 *
 * State model: [ForumDetailUiState]. Transitions: [ForumDetailReducer].
 */
interface ForumDetailContract {
    /** Compatibility alias: the screen state is [ForumDetailUiState]. */
    typealias State = ForumDetailUiState

    sealed interface Event {
        data object Retry : Event
        data object LoadRules : Event
        data object HideRules : Event
        data class OpenThread(val topicId: String) : Event
    }

    sealed interface Effect {
        data class NavigateToThread(val topicId: String) : Effect
    }
}
