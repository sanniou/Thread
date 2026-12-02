package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource

/** Everything that can happen to the wizard, including async analysis completions. */
sealed interface AddFeedSourceAction {
    data class AnalysisStarted(val url: String) : AddFeedSourceAction
    data class AnalysisFailed(val url: String, val error: String) : AddFeedSourceAction
    data class SourceConfirmed(val source: FeedSource) : AddFeedSourceAction
    data class SourceSelected(val source: FeedSource) : AddFeedSourceAction
    data object BackToInput : AddFeedSourceAction
}

/**
 * Pure, synchronous state transitions for the add/edit feed source wizard.
 *
 * No coroutines, networking or Compose here: given the same state and action the result is
 * always identical, which is what makes validation/analysis flows cheap to test.
 */
object AddFeedSourceReducer {

    fun reduce(
        state: AddFeedSourceUiState,
        action: AddFeedSourceAction,
    ): AddFeedSourceUiState = when (action) {
        is AddFeedSourceAction.AnalysisStarted -> state.copy(
            step = AddFeedSourceUiState.Step.ANALYZING,
            url = action.url,
            error = null,
        )

        is AddFeedSourceAction.AnalysisFailed -> state.copy(
            step = AddFeedSourceUiState.Step.ANALYSIS_FAILED,
            url = action.url,
            error = action.error,
        )

        is AddFeedSourceAction.SourceConfirmed -> state.copy(
            step = AddFeedSourceUiState.Step.CONFIRM_SOURCE,
            url = action.source.url,
            error = null,
            source = action.source,
        )

        is AddFeedSourceAction.SourceSelected -> state.copy(
            step = AddFeedSourceUiState.Step.CONFIRM_SOURCE,
            url = action.source.url,
            error = null,
            source = action.source,
        )

        AddFeedSourceAction.BackToInput -> AddFeedSourceUiState(
            step = AddFeedSourceUiState.Step.ENTER_URL,
        )
    }
}
