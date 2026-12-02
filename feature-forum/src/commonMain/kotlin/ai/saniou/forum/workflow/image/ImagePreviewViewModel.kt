package ai.saniou.forum.workflow.image

import ai.saniou.thread.domain.model.forum.Image
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.factory

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [ImagePreviewStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class ImagePreviewViewModel(
    imageProvider: ImageProvider?,
    initialImages: List<Image>,
    initialIndex: Int,
) : ScreenModel {

    private val holder = ImagePreviewStateHolder(
        dependencies = ImagePreviewDependencies(
            imageProvider = imageProvider,
            initialImages = initialImages,
            initialIndex = initialIndex,
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<ImagePreviewUiState> = holder.state

    /** Saving is handled by the platform [ImageSaver] in the UI, so no one-shot effect exists. */
    val effect: Flow<ImagePreviewContract.Effect> = emptyFlow()

    fun onEvent(event: ImagePreviewContract.Event) = holder.onEvent(event)
}

val imagePreviewViewModelModule = DI.Module("ImagePreviewViewModelModule") {
    bind<ImagePreviewViewModel>() with factory { params: ImagePreviewViewModelParams ->
        ImagePreviewViewModel(
            imageProvider = params.imageProvider,
            initialImages = params.initialImages,
            initialIndex = params.initialIndex,
        )
    }
}

data class ImagePreviewViewModelParams(
    val initialImages: List<Image>,
    val imageProvider: ImageProvider? = null,
    val initialIndex: Int = 0,
)
