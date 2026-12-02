package ai.saniou.forum.workflow.image

import ai.saniou.forum.workflow.runForumViewModelTest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [ImagePreviewViewModel]. The adapter takes navigation arguments directly
 * (no DI), builds the holder and forwards paging events without extra logic.
 */
class ImagePreviewViewModelTest {

    @Test
    fun initialImagesAndIndexAreExposedFromTheHolder() = runForumViewModelTest {
        val images = listOf(testImage("a"), testImage("b"), testImage("c"))
        val provider = FakeImageProvider(supportsPaging = true)

        val viewModel = ImagePreviewViewModel(
            imageProvider = provider,
            initialImages = images,
            initialIndex = 2,
        )

        assertEquals(images, viewModel.state.value.images)
        assertEquals(2, viewModel.state.value.initialIndex)
        assertFalse(viewModel.state.value.isLoading)
        // A paging provider keeps the list open for LoadMore.
        assertFalse(viewModel.state.value.endReached)
    }

    @Test
    fun aProviderWithoutPagingStartsEndReached() = runForumViewModelTest {
        val viewModel = ImagePreviewViewModel(
            imageProvider = FakeImageProvider(supportsPaging = false),
            initialImages = listOf(testImage("a")),
            initialIndex = 0,
        )

        assertTrue(viewModel.state.value.endReached)
    }

    @Test
    fun theProviderLoadsWhenNoInitialImagesAreGiven() = runForumViewModelTest {
        val provider = FakeImageProvider(
            supportsPaging = false,
            loadFlow = { flowOf(listOf(testImage("loaded"))) },
        )
        val viewModel = ImagePreviewViewModel(
            imageProvider = provider,
            initialImages = emptyList(),
            initialIndex = 0,
        )

        runCurrent()

        assertEquals(listOf("loaded"), viewModel.state.value.images.map { it.name })
        assertEquals(1, provider.loadCalls)
        assertFalse(viewModel.state.value.isLoading)
    }

    @Test
    fun loadMoreAppendsThroughTheProvider() = runForumViewModelTest {
        val provider = FakeImageProvider(
            supportsPaging = true,
            loadMoreResult = listOf(testImage("more")),
        )
        val viewModel = ImagePreviewViewModel(
            imageProvider = provider,
            initialImages = listOf(testImage("first")),
            initialIndex = 0,
        )

        viewModel.onEvent(ImagePreviewContract.Event.LoadMore)
        runCurrent()

        assertEquals(listOf(listOf(testImage("first"))), provider.loadMoreCalls)
        assertEquals(listOf("first", "more"), viewModel.state.value.images.map { it.name })
    }

    @Test
    fun saveImageIsAHandoffToThePlatformAndEmitsNoEffect() = runForumViewModelTest {
        val viewModel = ImagePreviewViewModel(
            imageProvider = null,
            initialImages = listOf(testImage("a")),
            initialIndex = 0,
        )
        val effects = mutableListOf<ImagePreviewContract.Effect>()
        backgroundScope.launch { viewModel.effect.collect { effects += it } }

        viewModel.onEvent(ImagePreviewContract.Event.SaveImage(0))
        runCurrent()

        assertFalse(viewModel.state.value.isSaving)
        assertTrue(effects.isEmpty())
    }
}
