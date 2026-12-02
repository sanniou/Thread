package ai.saniou.forum.workflow.reference

import ai.saniou.thread.domain.model.forum.Comment

/**
 * The single immutable UI state of the reference sheet.
 *
 * The quoted reply is kept while a new reference is loading (the sheet shows the previous
 * content with a progress indicator), matching the pre-refactor behavior.
 */
data class ReferenceUiState(
    val isLoading: Boolean = false,
    val reply: Comment? = null,
    val error: String? = null,
)
