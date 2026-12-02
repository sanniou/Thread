package ai.saniou.forum.workflow.init

import ai.saniou.coreui.state.UiStateWrapper

/**
 * The single immutable UI state of the source initialization screen.
 *
 * @property isInitialized one-shot signal the screen uses to leave the route
 * @property uiState Loading/Error/Success surface for the initialization action
 */
data class SourceInitUiState(
    val sourceName: String = "",
    val isInitialized: Boolean = false,
    val uiState: UiStateWrapper<Unit> = UiStateWrapper.Success(Unit),
)
