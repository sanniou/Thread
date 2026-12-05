package ai.saniou.thread.domain.usecase.thread

import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.usecase.support.FakeHistoryRepository
import ai.saniou.thread.domain.usecase.support.FakeTopicRepository
import ai.saniou.thread.domain.usecase.support.ImagePageCall
import ai.saniou.thread.domain.usecase.support.SubCommentsCall
import ai.saniou.thread.domain.usecase.support.TopicCommentsCall
import ai.saniou.thread.domain.usecase.support.TopicDetailCall
import ai.saniou.thread.domain.usecase.support.comment
import ai.saniou.thread.domain.usecase.support.image
import ai.saniou.thread.domain.usecase.support.topic
import ai.saniou.thread.domain.usecase.support.topicMetadata
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class TopicQueryUseCasesTest {
    @Test
    fun topicDetailForwardsIdsAndDefaultForceRefresh() = runTest {
        val repository = FakeTopicRepository().apply { detailFlow = flowOf(topic(id = "t9")) }

        val result = GetTopicDetailUseCase(repository)("nmb", "t9").toList()

        assertEquals(listOf("t9"), result.map { it.id })
        assertEquals(listOf(TopicDetailCall("nmb", "t9", forceRefresh = false)), repository.detailCalls)
    }

    @Test
    fun topicDetailForwardsForceRefresh() = runTest {
        val repository = FakeTopicRepository()

        GetTopicDetailUseCase(repository)("nmb", "t1", forceRefresh = true).toList()

        assertEquals(listOf(TopicDetailCall("nmb", "t1", forceRefresh = true)), repository.detailCalls)
    }

    @Test
    fun topicDetailPropagatesFlowError() = runTest {
        val repository = FakeTopicRepository().apply {
            detailFlow = flow { throw IllegalStateException("detail failed") }
        }

        val error = assertFailsWith<IllegalStateException> {
            GetTopicDetailUseCase(repository)("nmb", "t1").toList()
        }

        assertEquals("detail failed", error.message)
    }

    @Test
    fun topicMetadataForwardsAndReturnsRepositoryFlow() = runTest {
        val expected = topicMetadata(id = "t7")
        val repository = FakeTopicRepository().apply { metadataFlow = flowOf(expected) }

        val result = GetTopicMetadataUseCase(repository)("nmb", "t7").toList()

        assertEquals(listOf(expected), result)
        assertEquals(listOf(TopicDetailCall("nmb", "t7", forceRefresh = false)), repository.metadataCalls)
    }

    @Test
    fun topicMetadataForwardsForceRefresh() = runTest {
        val repository = FakeTopicRepository()

        GetTopicMetadataUseCase(repository)("nmb", "t1", forceRefresh = true).toList()

        assertEquals(listOf(TopicDetailCall("nmb", "t1", forceRefresh = true)), repository.metadataCalls)
    }

    @Test
    fun topicImagesDelegatesSourceAndThread() = runTest {
        val images = listOf(image("https://example.com/1.png"))
        val repository = FakeTopicRepository().apply { imagesFlow = flowOf(images) }

        val result = GetTopicImagesUseCase(repository)("tieba", "t3").toList()

        assertEquals(listOf(images), result)
        assertEquals(listOf("tieba" to "t3"), repository.imagesCalls)
    }

    @Test
    fun commentsPagerMapsThreadIdToTopicIdAndDefaults() = runTest {
        val repository = FakeTopicRepository()

        val flow = GetTopicCommentsUseCase(repository)(
            sourceId = "nmb",
            threadId = "t2",
            isPoOnly = true,
        )

        assertEquals(
            listOf(TopicCommentsCall("nmb", "t2", isPoOnly = true, initialPage = 1, isReverse = false)),
            repository.commentsPagerCalls,
        )
        assertSame(repository.commentsPagerFlow, flow)
    }

    @Test
    fun commentsPagerForwardsCustomPagingArguments() = runTest {
        val repository = FakeTopicRepository()

        GetTopicCommentsUseCase(repository)(
            sourceId = "nmb",
            threadId = "t2",
            isPoOnly = false,
            initialPage = 4,
            isReverse = true,
        )

        assertEquals(
            listOf(TopicCommentsCall("nmb", "t2", isPoOnly = false, initialPage = 4, isReverse = true)),
            repository.commentsPagerCalls,
        )
    }

    @Test
    fun rawCommentsPagerForwardsEveryArgument() = runTest {
        val repository = FakeTopicRepository()

        GetTopicCommentsPagerUseCase(repository)(
            sourceId = "nmb",
            topicId = "t5",
            isPoOnly = true,
            isReverse = true,
            startPage = 3,
        )

        assertEquals(
            listOf(TopicCommentsCall("nmb", "t5", isPoOnly = true, initialPage = 3, isReverse = true)),
            repository.commentsPagerCalls,
        )
    }

    @Test
    fun subCommentsReturnsSuccessPayloadAndForwardsPage() = runTest {
        val expected = SubCommentPage(comments = listOf(comment(id = "r2")), hasMore = true)
        val repository = FakeTopicRepository().apply { subCommentsResult = Result.success(expected) }

        val result = GetSubCommentsUseCase(repository)("nmb", "t1", "r1", 2)

        // The use case must forward the source's own `hasMore`, not recompute it.
        assertEquals(expected, result.getOrThrow())
        assertTrue(result.getOrThrow().hasMore)
        assertEquals(listOf(SubCommentsCall("nmb", "t1", "r1", 2)), repository.subCommentsCalls)
    }

    @Test
    fun subCommentsPropagatesFailure() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsResult = Result.failure(IllegalStateException("sub comments unavailable"))
        }

        val result = GetSubCommentsUseCase(repository)("nmb", "t1", "r1", 1)

        assertTrue(result.isFailure)
        assertEquals("sub comments unavailable", result.exceptionOrNull()?.message)
    }

    @Test
    fun imagePageForwardsDefaults() = runTest {
        val repository = FakeTopicRepository()

        FetchTopicImagePageUseCase(repository)(
            sourceId = "tieba",
            threadId = "t1",
            channelId = "42",
            channelName = "测试吧",
        )

        assertEquals(
            listOf(
                ImagePageCall(
                    sourceId = "tieba",
                    threadId = "t1",
                    channelId = "42",
                    channelName = "测试吧",
                    picId = "",
                    picIndex = "1",
                    seeLz = false,
                    forward = true,
                    batchSize = 10,
                ),
            ),
            repository.imagePageCalls,
        )
    }

    @Test
    fun imagePageForwardsExplicitCursorAndDirection() = runTest {
        val images = listOf(image())
        val repository = FakeTopicRepository().apply { imagePageResult = Result.success(images) }

        val result = FetchTopicImagePageUseCase(repository)(
            sourceId = "tieba",
            threadId = "t1",
            channelId = "42",
            channelName = "测试吧",
            picId = "pic-9",
            picIndex = "9",
            seeLz = true,
            forward = false,
            batchSize = 20,
        )

        assertEquals(images, result.getOrThrow())
        assertEquals("pic-9", repository.imagePageCalls.single().picId)
        assertEquals("9", repository.imagePageCalls.single().picIndex)
        assertTrue(repository.imagePageCalls.single().seeLz)
        assertEquals(false, repository.imagePageCalls.single().forward)
        assertEquals(20, repository.imagePageCalls.single().batchSize)
    }

    @Test
    fun lastReadCommentIdIsForwarded() = runTest {
        val repository = FakeTopicRepository()

        UpdateTopicLastReadCommentIdUseCase(repository)("nmb", "t1", "r8")

        assertEquals(listOf(Triple("nmb", "t1", "r8")), repository.lastReadCommentCalls)
    }

    @Test
    fun lastAccessTimeRecordsHistoryForLoadedTopic() = runTest {
        val topic = topic(id = "t4")
        val topics = FakeTopicRepository().apply { detailFlow = flowOf(topic) }
        val history = FakeHistoryRepository()
        val accessTimeMillis = 1_650_000_000_000L

        UpdateTopicLastAccessTimeUseCase(topics, history)("nmb", "t4", accessTimeMillis)

        val recorded = history.added.single()
        assertTrue(recorded is HistoryPost)
        assertEquals("t4", (recorded as HistoryPost).post.id)
        assertEquals(Instant.fromEpochMilliseconds(accessTimeMillis), recorded.accessTime)
        assertEquals(listOf(TopicDetailCall("nmb", "t4", forceRefresh = false)), topics.detailCalls)
    }

    @Test
    fun lastAccessTimeSkipsHistoryWhenTopicIsMissing() = runTest {
        val topics = FakeTopicRepository().apply { detailFlow = flowOf() }
        val history = FakeHistoryRepository()

        UpdateTopicLastAccessTimeUseCase(topics, history)("nmb", "missing", 1L)

        assertTrue(history.added.isEmpty())
    }

    @Test
    fun lastAccessTimePropagatesFlowFailure() = runTest {
        val topics = FakeTopicRepository().apply {
            detailFlow = flow { throw IllegalStateException("offline") }
        }
        val history = FakeHistoryRepository()

        val error = assertFailsWith<IllegalStateException> {
            UpdateTopicLastAccessTimeUseCase(topics, history)("nmb", "t1", 1L)
        }

        assertEquals("offline", error.message)
        assertTrue(history.added.isEmpty())
    }

    @Test
    fun imagePageFailureIsPropagated() = runTest {
        val repository = FakeTopicRepository().apply {
            imagePageResult = Result.failure(UnsupportedOperationException("no pic page"))
        }

        val result = FetchTopicImagePageUseCase(repository)("nmb", "t1", "c1", "综合")

        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun imageListEmptyIsSuccessful() = runTest {
        val repository = FakeTopicRepository().apply { imagesFlow = flowOf(emptyList<Image>()) }

        val result = GetTopicImagesUseCase(repository)("nmb", "t1").toList()

        assertEquals(listOf(emptyList<Image>()), result)
    }
}
