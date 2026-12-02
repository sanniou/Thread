package ai.saniou.forum.workflow.image

interface ImagePreviewContract {
    sealed interface Event {
        data object LoadMore : Event
        data class SaveImage(val index: Int) : Event
    }

    sealed interface Effect {
        data class ShowSnackbar(val message: String) : Effect
    }
}

val imagePreviewModule = org.kodein.di.DI.Module("ImagePreviewModule") {
    import(imagePreviewViewModelModule)
}
