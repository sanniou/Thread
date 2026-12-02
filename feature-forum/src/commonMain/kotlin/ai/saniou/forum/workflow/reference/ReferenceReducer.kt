package ai.saniou.forum.workflow.reference

import ai.saniou.thread.domain.model.forum.Comment

/** Everything that can happen to the reference sheet, including async completions. */
sealed interface ReferenceAction {
    data object Loading : ReferenceAction
    data class Loaded(val reply: Comment) : ReferenceAction
    data class LoadFailed(val message: String) : ReferenceAction
    data object Cleared : ReferenceAction
}

/**
 * Pure, synchronous state transitions for the reference sheet.
 *
 * No coroutines, repositories or resources here: given the same state and action the result
 * is always identical.
 */
object ReferenceReducer {
    fun reduce(state: ReferenceUiState, action: ReferenceAction): ReferenceUiState = when (action) {
        ReferenceAction.Loading -> state.copy(isLoading = true, error = null)

        is ReferenceAction.Loaded -> state.copy(isLoading = false, reply = action.reply)

        is ReferenceAction.LoadFailed -> state.copy(isLoading = false, error = action.message)

        ReferenceAction.Cleared -> ReferenceUiState()
    }
}
