package ai.saniou.forum.workflow.init

/**
 * Source initialization state and events.
 *
 * State model: [SourceInitUiState]. Transitions: [SourceInitReducer].
 */
interface SourceInitContract {
    /** Compatibility alias: the screen state is [SourceInitUiState]. */
    typealias State = SourceInitUiState

    sealed interface Event {
        data object CompleteInitialization : Event
    }
}
