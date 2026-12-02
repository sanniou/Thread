package ai.saniou.forum.workflow.source

import ai.saniou.thread.domain.model.source.SourceDescriptor

/** Everything that can happen to the source manager, including async completions. */
sealed interface SourceManagerAction {
    data class DescriptorsLoaded(val descriptors: List<SourceDescriptor>) : SourceManagerAction
    data object AddRequested : SourceManagerAction
    data class EditRequested(val descriptor: SourceDescriptor) : SourceManagerAction
    data object EditorDismissed : SourceManagerAction
    data object EditorClosed : SourceManagerAction
    data object SavingStarted : SourceManagerAction
    data object SavingFinished : SourceManagerAction
}

/**
 * Pure, synchronous transitions for the source manager. Saving is a gate: the reducer does
 * not decide whether a save may start, the holder does.
 */
object SourceManagerReducer {
    fun reduce(
        state: SourceManagerUiState,
        action: SourceManagerAction,
    ): SourceManagerUiState = when (action) {
        is SourceManagerAction.DescriptorsLoaded -> state.copy(
            descriptors = action.descriptors,
            isLoading = false,
        )

        SourceManagerAction.AddRequested -> state.copy(
            editing = null,
            showEditor = true,
        )

        is SourceManagerAction.EditRequested -> state.copy(
            editing = action.descriptor,
            showEditor = true,
        )

        SourceManagerAction.EditorDismissed -> state.copy(
            editing = null,
            showEditor = false,
        )

        SourceManagerAction.EditorClosed -> state.copy(
            editing = null,
            showEditor = false,
        )

        SourceManagerAction.SavingStarted -> state.copy(isSaving = true)
        SourceManagerAction.SavingFinished -> state.copy(isSaving = false)
    }
}
