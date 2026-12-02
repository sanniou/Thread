package ai.saniou.forum.workflow.image

import ai.saniou.forum.workflow.image.ImagePreviewContract.Event
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ImagePreviewStateHolderTest {

    @Test
    fun missingProviderMarksEndReachedWithoutLoading() = runTest {
        val holder = ImagePreviewStateHolder(imageDependencies(provider = null), backgroundScope)
        runCurrent()

        assertTrue(holder.state.value.endReached)
        assertFalse(holder.state.value.isLoading)
        assertTrue(holder.state.value.images.isEmpty())
    }

    @Test
    fun emptyInitialBatchTriggersFirstLoad() = runTest {
        val provider = FakeImageProvider(loadFlow = { flowOf(listOf(testImage("a"))) })
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)

        runCurrent()

        assertEquals(1, provider.loadCalls)
        assertEquals(listOf("a"), holder.state.value.images.map { it.name })
        assertFalse(holder.state.value.isLoading)
    }

    @Test
    fun initialBatchDoesNotTriggerALoad() = runTest {
        val provider = FakeImageProvider(loadFlow = { flowOf(listOf(testImage("remote"))) })
        val holder = ImagePreviewStateHolder(
            imageDependencies(provider, images = listOf(testImage("given"))),
            backgroundScope,
        )

        runCurrent()

        assertEquals(0, provider.loadCalls)
        assertEquals(listOf("given"), holder.state.value.images.map { it.name })
    }

    @Test
    fun firstLoadShowsLoadingBeforeTheBatchArrives() = runTest {
        val provider = FakeImageProvider(
            loadFlow = { flow { kotlinx.coroutines.delay(50); emit(listOf(testImage("a"))) } },
        )
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)

        runCurrent()
        assertTrue(holder.state.value.isLoading)

        advanceTimeBy(50)
        runCurrent()
        assertFalse(holder.state.value.isLoading)
        assertEquals(listOf("a"), holder.state.value.images.map { it.name })
    }

    @Test
    fun nonPagingSourceReachesEndAfterLoad() = runTest {
        val provider = FakeImageProvider(loadFlow = { flowOf(listOf(testImage("a"))) })
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)

        runCurrent()

        assertTrue(holder.state.value.endReached)
    }

    @Test
    fun loadMoreIsIgnoredWhileTheFirstLoadIsInFlight() = runTest {
        val provider = FakeImageProvider(
            supportsPaging = true,
            loadFlow = { flow { kotlinx.coroutines.delay(100); emit(listOf(testImage("a"))) } },
        )
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)
        runCurrent()
        assertTrue(holder.state.value.isLoading)

        holder.onEvent(Event.LoadMore)
        runCurrent()

        assertEquals(1, provider.loadCalls)
        assertTrue(provider.loadMoreCalls.isEmpty())
    }

    @Test
    fun pagingSourceAppendsOnLoadMore() = runTest {
        val provider = FakeImageProvider(supportsPaging = true)
        provider.loadMoreResult = listOf(testImage("b"))
        val holder = ImagePreviewStateHolder(
            imageDependencies(provider, images = listOf(testImage("a"))),
            backgroundScope,
        )
        runCurrent()

        holder.onEvent(Event.LoadMore)
        runCurrent()

        assertEquals(listOf(listOf(testImage("a"))), provider.loadMoreCalls)
        assertEquals(listOf("a", "b"), holder.state.value.images.map { it.name })
        assertFalse(holder.state.value.endReached)
    }

    @Test
    fun emptyAppendMarksEndReached() = runTest {
        val provider = FakeImageProvider(supportsPaging = true)
        val holder = ImagePreviewStateHolder(
            imageDependencies(provider, images = listOf(testImage("a"))),
            backgroundScope,
        )
        runCurrent()

        holder.onEvent(Event.LoadMore)
        runCurrent()

        assertEquals(listOf("a"), holder.state.value.images.map { it.name })
        assertTrue(holder.state.value.endReached)

        holder.onEvent(Event.LoadMore)
        runCurrent()
        assertEquals(1, provider.loadMoreCalls.size)
    }

    @Test
    fun appendFailureKeepsImagesAndRecordsMessage() = runTest {
        val provider = FakeImageProvider(supportsPaging = true).apply {
            loadMoreFailure = IllegalStateException("page 2 failed")
        }
        val holder = ImagePreviewStateHolder(
            imageDependencies(provider, images = listOf(testImage("a"))),
            backgroundScope,
        )
        runCurrent()

        holder.onEvent(Event.LoadMore)
        runCurrent()

        assertEquals(listOf("a"), holder.state.value.images.map { it.name })
        assertFalse(holder.state.value.isLoading)
        assertEquals("page 2 failed", holder.state.value.error)
    }

    @Test
    fun loadFailureKeepsImagesAndRecordsMessage() = runTest {
        val provider = FakeImageProvider(
            loadFlow = { flow { throw IllegalStateException("offline") } },
        )
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)

        runCurrent()

        assertFalse(holder.state.value.isLoading)
        assertEquals("offline", holder.state.value.error)
    }

    @Test
    fun nonPagingLoadMoreFallsBackToAFullReload() = runTest {
        val provider = FakeImageProvider(loadFlow = { flowOf(listOf(testImage("a"))) })
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)
        runCurrent()

        // Non-paging provider already marked the list complete; the reload guard applies.
        holder.onEvent(Event.LoadMore)
        runCurrent()

        assertEquals(1, provider.loadCalls)
    }

    @Test
    fun saveImageEventIsANoOp() = runTest {
        val provider = FakeImageProvider(loadFlow = { flowOf(listOf(testImage("a"))) })
        val holder = ImagePreviewStateHolder(imageDependencies(provider), backgroundScope)
        runCurrent()
        val before = holder.state.value

        holder.onEvent(Event.SaveImage(0))
        runCurrent()

        assertEquals(before, holder.state.value)
    }
}
