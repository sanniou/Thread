package ai.saniou.forum.workflow.image

import ai.saniou.thread.domain.model.forum.Image

/** Everything that can happen to the image preview, including async completions. */
sealed interface ImagePreviewAction {
    /**
     * Seeds the state from the navigation arguments. [hasProvider] / [supportsPaging] decide
     * whether more images can ever arrive.
     */
    data class Initialized(
        val images: List<Image>,
        val initialIndex: Int,
        val hasProvider: Boolean,
        val supportsPaging: Boolean,
    ) : ImagePreviewAction

    data object LoadStarted : ImagePreviewAction
    data class Loaded(val images: List<Image>, val supportsPaging: Boolean) : ImagePreviewAction
    data class LoadFailed(val message: String?) : ImagePreviewAction
    data object AppendStarted : ImagePreviewAction

    /** [images] is the appended batch; an empty batch means the provider is exhausted. */
    data class Appended(val images: List<Image>) : ImagePreviewAction
}

/**
 * Pure, synchronous state transitions for the image preview.
 *
 * A full load replaces the list only when the provider returned something; an append never
 * drops already visible images. Both rules match the pre-refactor behavior.
 */
object ImagePreviewReducer {
    fun reduce(state: ImagePreviewUiState, action: ImagePreviewAction): ImagePreviewUiState =
        when (action) {
            is ImagePreviewAction.Initialized -> state.copy(
                images = action.images,
                initialIndex = action.initialIndex,
                endReached = !action.hasProvider ||
                    (!action.supportsPaging && action.images.isNotEmpty()),
            )

            ImagePreviewAction.LoadStarted -> state.copy(isLoading = true)

            is ImagePreviewAction.Loaded -> state.copy(
                isLoading = false,
                images = if (action.images.isNotEmpty()) action.images else state.images,
                endReached = !action.supportsPaging || action.images.isEmpty(),
            )

            is ImagePreviewAction.LoadFailed -> state.copy(
                isLoading = false,
                error = action.message,
            )

            ImagePreviewAction.AppendStarted -> state.copy(isLoading = true)

            is ImagePreviewAction.Appended -> state.copy(
                isLoading = false,
                images = if (action.images.isEmpty()) {
                    state.images
                } else {
                    state.images + action.images
                },
                endReached = action.images.isEmpty(),
            )
        }
}
