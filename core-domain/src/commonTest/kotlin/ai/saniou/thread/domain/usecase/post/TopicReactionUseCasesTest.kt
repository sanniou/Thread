package ai.saniou.thread.domain.usecase.post

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.usecase.support.FakeFavoriteRepository
import ai.saniou.thread.domain.usecase.support.FakeReactionRepository
import ai.saniou.thread.domain.usecase.support.FakeReferenceRepository
import ai.saniou.thread.domain.usecase.support.NotInterestedCall
import ai.saniou.thread.domain.usecase.support.channel
import ai.saniou.thread.domain.usecase.support.comment
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopicReactionUseCasesTest {
    @Test
    fun upvoteForwardsAndReturnsSuccess() = runTest {
        val repository = FakeReactionRepository()

        val result = UpvoteTopicUseCase(repository)("nmb", "t1")

        assertTrue(result.isSuccess)
        assertEquals(listOf("nmb" to "t1"), repository.upvoteCalls)
        assertTrue(repository.downvoteCalls.isEmpty())
    }

    @Test
    fun upvotePropagatesFailure() = runTest {
        val repository = FakeReactionRepository().apply {
            upvoteResult = Result.failure(IllegalStateException("already voted"))
        }

        val result = UpvoteTopicUseCase(repository)("nmb", "t1")

        assertEquals("already voted", result.exceptionOrNull()?.message)
    }

    @Test
    fun downvoteForwardsAndReturnsSuccess() = runTest {
        val repository = FakeReactionRepository()

        val result = DownvoteTopicUseCase(repository)("nmb", "t1")

        assertTrue(result.isSuccess)
        assertEquals(listOf("nmb" to "t1"), repository.downvoteCalls)
        assertTrue(repository.upvoteCalls.isEmpty())
    }

    @Test
    fun downvotePropagatesFailure() = runTest {
        val repository = FakeReactionRepository().apply {
            downvoteResult = Result.failure(UnsupportedOperationException("no downvote"))
        }

        val result = DownvoteTopicUseCase(repository)("nmb", "t1")

        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun notInterestedForwardsDefaults() = runTest {
        val repository = FakeReactionRepository()

        SubmitNotInterestedUseCase(repository)("nmb", "t1")

        assertEquals(
            listOf(NotInterestedCall("nmb", "t1", null, "", "", 0L)),
            repository.notInterestedCalls,
        )
    }

    @Test
    fun notInterestedForwardsEveryOptionalField() = runTest {
        val repository = FakeReactionRepository().apply {
            notInterestedResult = Result.success("submitted")
        }

        val result = SubmitNotInterestedUseCase(repository)(
            sourceId = "tieba",
            topicId = "t2",
            channelId = "42",
            reasonIds = "1,3",
            extra = "{\"a\":1}",
            clickTimeMs = 1234L,
        )

        assertEquals("submitted", result.getOrThrow())
        assertEquals(
            listOf(NotInterestedCall("tieba", "t2", "42", "1,3", "{\"a\":1}", 1234L)),
            repository.notInterestedCalls,
        )
    }

    @Test
    fun notInterestedPropagatesFailure() = runTest {
        val repository = FakeReactionRepository().apply {
            notInterestedResult = Result.failure(IllegalStateException("rejected"))
        }

        val result = SubmitNotInterestedUseCase(repository)("nmb", "t1")

        assertEquals("rejected", result.exceptionOrNull()?.message)
    }

    @Test
    fun referenceDelegatesIdAndReturnsFlow() = runTest {
        val expected = comment(id = "r5")
        val repository = FakeReferenceRepository().apply { referenceFlow = flowOf(expected) }

        val result = GetReferenceUseCase(repository)(55L).toList()

        assertEquals(listOf(expected), result)
        assertEquals(listOf(55L), repository.calls)
    }

    @Test
    fun isFavoriteDelegatesSourceAndChannel() = runTest {
        val repository = FakeFavoriteRepository().apply { isFavoriteFlow = flowOf(true) }

        val result = IsFavoriteUseCase(repository)("nmb", "c1").toList()

        assertEquals(listOf(true), result)
        assertEquals(listOf("nmb" to "c1"), repository.isFavoriteCalls)
    }

    @Test
    fun toggleFavoriteForwardsChannelSideEffect() = runTest {
        val repository = FakeFavoriteRepository()
        val target: Channel = channel(id = "c9")

        ToggleFavoriteUseCase(repository)("nmb", target)

        assertEquals(listOf("nmb" to target), repository.toggleCalls)
    }
}
