package ai.saniou.forum.workflow.image

import ai.saniou.thread.domain.model.forum.Image
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Regression tests for the viewer's ScreenModel tag: it must be stable (no provider instance
 * identity) and still tell different viewer routes apart.
 */
class ImagePreviewScreenModelKeyTest {

    @Test
    fun equalArgumentsShareTheKeyEvenWithFreshProviderInstances() {
        val first = ImagePreviewViewModelParams(
            initialImages = listOf(testImage("a"), testImage("b")),
            imageProvider = FakeImageProvider(supportsPaging = true),
            initialIndex = 1,
        )
        val second = ImagePreviewViewModelParams(
            initialImages = listOf(testImage("a"), testImage("b")),
            imageProvider = FakeImageProvider(supportsPaging = true),
            initialIndex = 1,
        )

        assertEquals(first.screenModelKey(), second.screenModelKey())
    }

    @Test
    fun initialIndexTakesPartInTheKey() {
        val params = ImagePreviewViewModelParams(listOf(testImage("a")), initialIndex = 0)

        assertNotEquals(
            params.screenModelKey(),
            params.copy(initialIndex = 1).screenModelKey(),
        )
    }

    @Test
    fun differentImagesGetDifferentKeys() {
        val single = ImagePreviewViewModelParams(listOf(testImage("a")))
        val otherUrl = ImagePreviewViewModelParams(
            listOf(testImage("a").copy(originalUrl = "https://example.test/other.jpg")),
        )
        val twoConcatenated = ImagePreviewViewModelParams(
            listOf(testImage("a"), testImage("b")),
        )
        val oneWithJoinedUrl = ImagePreviewViewModelParams(
            listOf(testImage("a").copy(originalUrl = testImage("a").originalUrl + testImage("b").originalUrl)),
        )

        assertNotEquals(single.screenModelKey(), otherUrl.screenModelKey())
        assertNotEquals(single.screenModelKey(), twoConcatenated.screenModelKey())
        assertNotEquals(twoConcatenated.screenModelKey(), oneWithJoinedUrl.screenModelKey())
    }

    @Test
    fun providerPresenceAndKindTakePartInTheKey() {
        val images = listOf(testImage("a"))
        val withoutProvider = ImagePreviewViewModelParams(images)
        val withPagingProvider = ImagePreviewViewModelParams(images, FakeImageProvider())
        val withOtherProvider = ImagePreviewViewModelParams(images, AnotherImageProvider())

        assertNotEquals(withoutProvider.screenModelKey(), withPagingProvider.screenModelKey())
        assertNotEquals(withPagingProvider.screenModelKey(), withOtherProvider.screenModelKey())
    }

    @Test
    fun pagingNameTakesPartInTheKey() {
        val named = ImagePreviewViewModelParams(listOf(testImage("a")))

        assertNotEquals(named.screenModelKey(), ImagePreviewViewModelParams(
            listOf(testImage("a").copy(name = "2")),
        ).screenModelKey())
    }
}

private class AnotherImageProvider : ImageProvider {
    override fun load(): Flow<List<Image>> = flowOf(emptyList())
}
