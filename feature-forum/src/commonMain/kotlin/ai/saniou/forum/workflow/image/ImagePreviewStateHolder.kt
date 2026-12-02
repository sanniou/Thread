package ai.saniou.forum.workflow.image

import ai.saniou.thread.domain.model.forum.Image
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The narrow dependency set of the image preview: just the optional paging provider and the
 * navigation arguments. No DI, Compose or Android types.
 */
data class ImagePreviewDependencies(
    val imageProvider: ImageProvider?,
    val initialImages: List<Image>,
    val initialIndex: Int = 0,
) {
    val supportsPaging: Boolean get() = imageProvider?.supportsPaging == true
}

/**
 * Owns image loading/paging orchestration. Only the first successful load may populate the
 * list from scratch; later `LoadMore` events append through [ImageProvider.loadMore].
 *
 * A started load cancels the previous collector so a slow stale load cannot replace a newer
 * batch. The holder is a plain class and runs on the injected [scope].
 */
class ImagePreviewStateHolder(
    private val dependencies: ImagePreviewDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        ImagePreviewReducer.reduce(
            ImagePreviewUiState(),
            ImagePreviewAction.Initialized(
                images = dependencies.initialImages,
                initialIndex = dependencies.initialIndex,
                hasProvider = dependencies.imageProvider != null,
                supportsPaging = dependencies.supportsPaging,
            ),
        ),
    )
    val state: StateFlow<ImagePreviewUiState> = _state.asStateFlow()

    /** Whether a first batch already exists, so `LoadMore` may append instead of reloading. */
    private var initialLoadDone = dependencies.initialImages.isNotEmpty()

    private var loadJob: Job? = null

    init {
        if (dependencies.initialImages.isEmpty()) {
            loadImages()
        }
    }

    fun onEvent(event: ImagePreviewContract.Event) {
        when (event) {
            ImagePreviewContract.Event.LoadMore -> {
                if (dependencies.supportsPaging && initialLoadDone) {
                    loadMorePaged()
                } else {
                    loadImages()
                }
            }

            // The platform ImageSaver saves directly from the UI; nothing to orchestrate here.
            is ImagePreviewContract.Event.SaveImage -> Unit
        }
    }

    private fun loadImages() {
        if (_state.value.isLoading || _state.value.endReached) return
        val provider = dependencies.imageProvider ?: return

        loadJob?.cancel()
        loadJob = scope.launch {
            provider.load()
                .onStart { dispatch(ImagePreviewAction.LoadStarted) }
                .onEach { newImages ->
                    initialLoadDone = true
                    dispatch(
                        ImagePreviewAction.Loaded(
                            images = newImages,
                            supportsPaging = dependencies.supportsPaging,
                        ),
                    )
                }
                .catch { error -> dispatch(ImagePreviewAction.LoadFailed(error.message)) }
                .collect { }
        }
    }

    private fun loadMorePaged() {
        val provider = dependencies.imageProvider ?: return
        if (_state.value.isLoading || _state.value.endReached) return

        loadJob?.cancel()
        loadJob = scope.launch {
            dispatch(ImagePreviewAction.AppendStarted)
            try {
                val more = provider.loadMore(_state.value.images)
                dispatch(ImagePreviewAction.Appended(more))
            } catch (error: Exception) {
                dispatch(ImagePreviewAction.LoadFailed(error.message))
            }
        }
    }

    private fun dispatch(action: ImagePreviewAction) {
        _state.update { ImagePreviewReducer.reduce(it, action) }
    }
}
