package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.formFields
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Contract coverage for the owner's moderation queue.
 *
 * Routes and payload shape come from the reference client
 * (`CFluxDo/lib/services/discourse/_reviewables.dart:17-46`): `GET /posts/{u}/pending.json`
 * answers `{pending_posts:[…]}`, and `DELETE /review/{id}` answers 404 once the queue no longer
 * holds the row — which is the caller's goal, not a failure. Split from
 * `DiscourseProfileExtrasContractTest` so each file covers one API surface.
 */
class DiscoursePendingPostContractTest {

    @Test
    fun pendingReadsTheOwnersQueueAndKeepsANewTopicWithoutATopicId() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/posts/alice/pending.json",
                status = 200,
                body = PENDING_BODY,
            ),
        ).use { contract ->
            val posts = contract.extrasUserProfile().getPendingPosts("alice").getOrThrow()

            assertEquals("/posts/alice/pending.json", contract.harness.requests.single().path)
            assertEquals(2, posts.size)
            assertTrue(posts.first().isNewTopic, "a queued new topic has no topic_id")
            assertNull(posts.first().topicId)
            assertEquals("关于待审主题", posts.first().title)
            assertEquals("2", posts[1].topicId, "topic_id is numeric in the payload")
            assertTrue(!posts[1].isNewTopic)
        }
    }

    @Test
    fun withdrawingAQueuedPostDeletesItsReviewableId() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Delete,
                path = "/review/7001",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            contract.extrasUserProfile().withdrawPendingPost("7001").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Delete.value, request.method)
            assertEquals("/review/7001", request.path)
            assertEquals(emptyMap(), request.formFields())
        }
    }

    @Test
    fun a404OnWithdrawMeansItWasAlreadyGoneSoTheRowMayDisappear() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Delete,
                path = "/review/7001",
                status = 404,
                body = """{"errors":["找不到该审核项"]}""",
            ),
        ).use { contract ->
            val result = contract.extrasUserProfile().withdrawPendingPost("7001")

            assertTrue(
                result.isSuccess,
                "the reviewable is gone, which is exactly what the caller asked for",
            )
        }
    }

    @Test
    fun a500OnWithdrawIsAFailureSoTheRowStays() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Delete,
                path = "/review/7001",
                status = 500,
                body = """{"errors":["服务器错误"]}""",
            ),
        ).use { contract ->
            val result = contract.extrasUserProfile().withdrawPendingPost("7001")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("服务器错误"))
        }
    }

    private companion object {
        val PENDING_BODY = """
            {"pending_posts":[
              {"id":7001,"raw":"这是一个等待审核的新主题。","title":"关于待审主题",
               "topic_id":null,"category_id":5,"created_at":"2026-01-05T00:00:00Z"},
              {"id":7002,"raw":"这是一条等待审核的回复。","topic_id":2,
               "category_id":5,"created_at":"2026-01-04T00:00:00Z"}
            ]}
        """.trimIndent()
    }
}
