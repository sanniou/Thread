package ai.saniou.forum.workflow.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImagePreviewReducerTest {

    private fun reduce(state: ImagePreviewUiState, action: ImagePreviewAction) =
        ImagePreviewReducer.reduce(state, action)

    private fun initialized(
        images: List<ai.saniou.thread.domain.model.forum.Image> = emptyList(),
        hasProvider: Boolean = true,
        supportsPaging: Boolean = false,
    ) = reduce(
        ImagePreviewUiState(),
        ImagePreviewAction.Initialized(
            images = images,
            initialIndex = 0,
            hasProvider = hasProvider,
            supportsPaging = supportsPaging,
        ),
    )

    @Test
    fun noProviderMeansEndReachedImmediately() {
        assertTrue(initialized(hasProvider = false).endReached)
    }

    @Test
    fun initialBatchWithoutPagingIsComplete() {
        val state = initialized(images = listOf(testImage("a")), supportsPaging = false)

        assertEquals(listOf("a"), state.images.map { it.name })
        assertTrue(state.endReached)
    }

    @Test
    fun initialBatchWithPagingCanLoadMore() {
        assertFalse(initialized(images = listOf(testImage("a")), supportsPaging = true).endReached)
    }

    @Test
    fun emptyInitialBatchWithPagingStillLoads() {
        assertFalse(initialized(supportsPaging = true).endReached)
    }

    @Test
    fun loadStartedMarksLoadingWithoutClearingError() {
        val state = reduce(
            ImagePreviewUiState(error = "old"),
            ImagePreviewAction.LoadStarted,
        )

        assertTrue(state.isLoading)
        assertEquals("old", state.error)
    }

    @Test
    fun loadedReplacesPlaceholderImages() {
        val state = reduce(
            ImagePreviewUiState(isLoading = true, images = listOf(testImage("placeholder"))),
            ImagePreviewAction.Loaded(
                images = listOf(testImage("real")),
                supportsPaging = true,
            ),
        )

        assertFalse(state.isLoading)
        assertEquals(listOf("real"), state.images.map { it.name })
        assertFalse(state.endReached)
    }

    @Test
    fun emptyLoadKeepsExistingImagesAndMarksEnd() {
        val state = reduce(
            ImagePreviewUiState(isLoading = true, images = listOf(testImage("a"))),
            ImagePreviewAction.Loaded(images = emptyList(), supportsPaging = true),
        )

        assertEquals(listOf("a"), state.images.map { it.name })
        assertTrue(state.endReached)
        assertFalse(state.isLoading)
    }

    @Test
    fun nonPagingLoadMarksEndEvenWhenImagesArrive() {
        val state = reduce(
            ImagePreviewUiState(isLoading = true),
            ImagePreviewAction.Loaded(images = listOf(testImage("a")), supportsPaging = false),
        )

        assertTrue(state.endReached)
    }

    @Test
    fun loadFailureStopsLoadingKeepsImagesAndRecordsMessage() {
        val state = reduce(
            ImagePreviewUiState(isLoading = true, images = listOf(testImage("a"))),
            ImagePreviewAction.LoadFailed("timeout"),
        )

        assertFalse(state.isLoading)
        assertEquals(listOf("a"), state.images.map { it.name })
        assertEquals("timeout", state.error)
    }

    @Test
    fun loadFailureWithoutMessageKeepsErrorNull() {
        assertNull(reduce(ImagePreviewUiState(), ImagePreviewAction.LoadFailed(null)).error)
    }

    @Test
    fun appendStartedMarksLoading() {
        assertTrue(reduce(ImagePreviewUiState(), ImagePreviewAction.AppendStarted).isLoading)
    }

    @Test
    fun appendedBatchIsAddedToTheEnd() {
        val state = reduce(
            ImagePreviewUiState(isLoading = true, images = listOf(testImage("a"))),
            ImagePreviewAction.Appended(listOf(testImage("b"), testImage("c"))),
        )

        assertFalse(state.isLoading)
        assertEquals(listOf("a", "b", "c"), state.images.map { it.name })
        assertFalse(state.endReached)
    }

    @Test
    fun emptyAppendKeepsImagesAndMarksEnd() {
        val state = reduce(
            ImagePreviewUiState(isLoading = true, images = listOf(testImage("a"))),
            ImagePreviewAction.Appended(emptyList()),
        )

        assertEquals(listOf("a"), state.images.map { it.name })
        assertTrue(state.endReached)
    }
}
