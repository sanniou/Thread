package ai.saniou.forum.workflow.source

import ai.saniou.thread.domain.model.source.SourceDescriptor

/**
 * The single immutable UI state of the source manager.
 *
 * @property editing descriptor being edited; null means「add」
 * @property showEditor whether the discourse editor sheet is open
 */
data class SourceManagerUiState(
    val descriptors: List<SourceDescriptor> = emptyList(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val editing: SourceDescriptor? = null,
    val showEditor: Boolean = false,
)
