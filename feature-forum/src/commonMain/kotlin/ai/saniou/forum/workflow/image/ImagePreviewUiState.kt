package ai.saniou.forum.workflow.image

import ai.saniou.thread.domain.model.forum.Image

/**
 * The single immutable UI state of the image preview screen.
 *
 * Saving is delegated to the platform [ImageSaver] from the UI, so the save fields are only
 * carried for API compatibility; loading/paging is the state machine the holder drives.
 */
data class ImagePreviewUiState(
    val images: List<Image> = emptyList(),
    val initialIndex: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
    val isSaving: Boolean = false,
    val saveSuccess: Boolean = false,
    val saveError: String? = null,
    val endReached: Boolean = false,
)
