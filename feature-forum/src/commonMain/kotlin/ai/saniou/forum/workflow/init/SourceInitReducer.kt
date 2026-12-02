package ai.saniou.forum.workflow.init

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper

/** Everything that can happen to source initialization, including async completions. */
sealed interface SourceInitAction {
    data object InitializationStarted : SourceInitAction
    data object InitializationSucceeded : SourceInitAction
    data class InitializationFailed(val error: AppError) : SourceInitAction
}

/** Pure, synchronous transitions for source initialization. */
object SourceInitReducer {
    fun reduce(
        state: SourceInitUiState,
        action: SourceInitAction,
    ): SourceInitUiState = when (action) {
        SourceInitAction.InitializationStarted -> state.copy(
            uiState = UiStateWrapper.Loading,
        )

        SourceInitAction.InitializationSucceeded -> state.copy(
            isInitialized = true,
            uiState = UiStateWrapper.Success(Unit),
        )

        is SourceInitAction.InitializationFailed -> state.copy(
            uiState = UiStateWrapper.Error(action.error),
        )
    }
}
