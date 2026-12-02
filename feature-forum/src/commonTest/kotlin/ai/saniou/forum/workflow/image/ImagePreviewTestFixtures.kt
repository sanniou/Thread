package ai.saniou.forum.workflow.image

import ai.saniou.thread.domain.model.forum.Image
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal fun testImage(id: String): Image = Image(
    originalUrl = "https://example.test/$id-original.jpg",
    thumbnailUrl = "https://example.test/$id-thumb.jpg",
    name = id,
)

internal class FakeImageProvider(
    override val supportsPaging: Boolean = false,
    var loadFlow: () -> Flow<List<Image>> = { flowOf(emptyList()) },
    var loadMoreResult: List<Image> = emptyList(),
) : ImageProvider {
    var loadCalls = 0
    val loadMoreCalls = mutableListOf<List<Image>>()
    var loadMoreFailure: Throwable? = null

    override fun load(): Flow<List<Image>> {
        loadCalls += 1
        return loadFlow()
    }

    override suspend fun loadMore(current: List<Image>): List<Image> {
        loadMoreCalls += current
        loadMoreFailure?.let { throw it }
        return loadMoreResult
    }
}

internal fun imageDependencies(
    provider: ImageProvider?,
    images: List<Image> = emptyList(),
    initialIndex: Int = 0,
): ImagePreviewDependencies = ImagePreviewDependencies(
    imageProvider = provider,
    initialImages = images,
    initialIndex = initialIndex,
)
