package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource

/**
 * The single immutable UI state of the add/edit feed source wizard.
 *
 * Transitions are produced only by [AddFeedSourceReducer]; the screen renders [step].
 */
data class AddFeedSourceUiState(
    val step: Step = Step.ENTER_URL,
    /** Target URL while analyzing / after a failed analysis. */
    val url: String = "",
    val error: String? = null,
    val discoveredSources: List<FeedSource> = emptyList(),
    /** Source awaiting confirmation; non-null in [Step.CONFIRM_SOURCE]. */
    val source: FeedSource? = null,
) {
    enum class Step {
        ENTER_URL,
        ANALYZING,
        ANALYSIS_FAILED,
        SELECT_SOURCE,
        CONFIRM_SOURCE,
    }

    companion object {
        /** Edit mode starts directly on the confirmation step, exactly like the old wizard. */
        fun initial(sourceToEdit: FeedSource? = null): AddFeedSourceUiState =
            if (sourceToEdit != null) {
                AddFeedSourceUiState(
                    step = Step.CONFIRM_SOURCE,
                    url = sourceToEdit.url,
                    source = sourceToEdit,
                )
            } else {
                AddFeedSourceUiState()
            }
    }
}
