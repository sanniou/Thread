package ai.saniou.thread.domain.usecase.post

import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.usecase.support.FakePostDraftRepository
import ai.saniou.thread.domain.usecase.support.FakePostRepository
import ai.saniou.thread.domain.usecase.support.draftKey
import ai.saniou.thread.domain.usecase.support.savedDraft
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PostingUseCasesTest {
    @Test
    fun createThreadForwardsDraftAndReturnsResult() = runTest {
        val repository = FakePostRepository().apply {
            threadResult = PostResult(sourceId = "nmb", topicId = "t99", message = "ok")
        }
        val draft = PostDraft(content = "新帖", title = "标题")

        val result = CreateThreadUseCase(repository)("nmb", "c1", draft)

        assertEquals("t99", result.topicId)
        assertEquals(listOf(Triple("nmb", "c1", draft)), repository.threadCalls)
    }

    @Test
    fun createThreadPropagatesRepositoryError() = runTest {
        val repository = object : ai.saniou.thread.domain.repository.PostRepository {
            override suspend fun createThread(
                sourceId: String,
                channelId: String,
                draft: PostDraft,
            ): PostResult = throw IllegalStateException("posting disabled")

            override suspend fun createReply(
                sourceId: String,
                topicId: String,
                draft: PostDraft,
            ): PostResult = error("unused")
        }

        val error = assertFailsWith<IllegalStateException> {
            CreateThreadUseCase(repository)("nmb", "c1", PostDraft(content = "x"))
        }

        assertEquals("posting disabled", error.message)
    }

    @Test
    fun createReplyForwardsDraftToTopic() = runTest {
        val repository = FakePostRepository()
        val draft = PostDraft(content = "回复", quotePostId = "r1")

        val result = CreateReplyUseCase(repository)("nmb", "t1", draft)

        assertEquals("r1", result.postId)
        assertEquals(listOf(Triple("nmb", "t1", draft)), repository.replyCalls)
    }

    @Test
    fun createReplyPropagatesFailure() = runTest {
        val repository = object : ai.saniou.thread.domain.repository.PostRepository {
            override suspend fun createThread(
                sourceId: String,
                channelId: String,
                draft: PostDraft,
            ): PostResult = error("unused")

            override suspend fun createReply(
                sourceId: String,
                topicId: String,
                draft: PostDraft,
            ): PostResult = throw IllegalArgumentException("thread closed")
        }

        val error = assertFailsWith<IllegalArgumentException> {
            CreateReplyUseCase(repository)("nmb", "t1", PostDraft())
        }

        assertEquals("thread closed", error.message)
    }
}

class PostDraftUseCasesTest {
    @Test
    fun observeReturnsRepositoryFlow() = runTest {
        val expected = listOf(savedDraft())
        val repository = FakePostDraftRepository().apply { draftsFlow = flowOf(expected) }

        val result = ObservePostDraftsUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
    }

    @Test
    fun getReturnsStoredDraftAndForwardsKey() = runTest {
        val stored = savedDraft()
        val repository = FakePostDraftRepository().apply { storedDraft = stored }
        val key = draftKey(targetKind = PostDraftTargetKind.TOPIC, targetId = "t1")

        val result = GetPostDraftUseCase(repository)(key)

        assertSame(stored, result)
        assertEquals(listOf(key), repository.getCalls)
    }

    @Test
    fun getReturnsNullForMissingDraft() = runTest {
        val repository = FakePostDraftRepository()

        val result = GetPostDraftUseCase(repository)(draftKey())

        assertNull(result)
        assertEquals(1, repository.getCalls.size)
    }

    @Test
    fun savePersistsExactDraft() = runTest {
        val repository = FakePostDraftRepository()
        val draft = savedDraft()

        SavePostDraftUseCase(repository)(draft)

        assertEquals(listOf(draft), repository.saved)
    }

    @Test
    fun discardForwardsKey() = runTest {
        val repository = FakePostDraftRepository()
        val key = draftKey(targetKind = PostDraftTargetKind.CHANNEL, targetId = "c2")

        DiscardPostDraftUseCase(repository)(key)

        assertEquals(listOf(key), repository.discarded)
        assertTrue(repository.saved.isEmpty())
    }
}
