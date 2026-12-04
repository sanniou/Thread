package ai.saniou.thread.data.source.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `/api/v1/statuses/{id}/context` contract for the ActivityPub adapter.
 *
 * Every case pins the request (method, path, bearer header) and the parse of both
 * `ancestors` and `descendants`; the failure case proves a non-2xx answer is a real
 * failure rather than an empty conversation.
 */
class ActivityPubConversationContractTest {

    private val token = "test-token"

    @Test
    fun contextParsesAncestorsAndDescendantsFromOneStatusList() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals("GET", request.method.value)
            assertEquals("/api/v1/statuses/post-1/context", request.url.encodedPath)
            assertEquals("Bearer $token", request.headers[HttpHeaders.Authorization])
            respond(
                content = CONTEXT_JSON,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val connector = ActivityPubSocialConnector(
            sourceId = "mastodon",
            baseUrl = "https://social.example/",
            accessToken = token,
            client = HttpClient(engine),
        )

        val conversation = connector.conversation("post-1").getOrThrow()

        assertEquals("post-1", conversation.postId)
        assertEquals(listOf("ancestor-1"), conversation.ancestors.map { it.id })
        assertEquals(listOf("reply-1", "reply-2"), conversation.descendants.map { it.id })

        val parent = conversation.ancestors.single()
        assertEquals("mastodon", parent.sourceId)
        assertEquals("上游作者", parent.author.displayName)
        assertEquals("https://social.example/@upstream/post-1", parent.canonicalUrl)

        val reply = conversation.descendants.first()
        assertEquals("reply@social.example", reply.author.handle)
        assertEquals("<p>回复 1</p>", reply.body)
        assertEquals("post-1", reply.replyToId)
        assertEquals(2L, reply.interactionCounts[SocialInteraction.LIKE])
        assertEquals(1, reply.media.size)
        assertEquals("https://social.example/media/r1.png", reply.media.single().url)
        assertEquals("https://social.example/media/r1-preview.png", reply.media.single().previewUrl)

        val second = conversation.descendants.last()
        assertEquals("警示回复", second.contentWarning)
        assertEquals("reply-1", second.replyToId, "a nested reply keeps its own parent id")
    }

    @Test
    fun aNonSuccessContextAnswerIsAFailureNotAnEmptyConversation() = runBlocking {
        val engine = MockEngine {
            respond(
                content = "{\"error\":\"Record not found\"}",
                status = HttpStatusCode.NotFound,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val connector = ActivityPubSocialConnector(
            sourceId = "mastodon",
            baseUrl = "https://social.example",
            accessToken = token,
            client = HttpClient(engine),
        )

        val result = connector.conversation("missing")

        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue(message.contains("ActivityPub context failed"), message)
        assertTrue(message.contains("404"), message)
    }

    @Test
    fun aConnectorWithoutTheEndpointFailsHonestly() = runBlocking {
        // The default port implementation is the "unsupported platform" answer.
        val connector = object : ai.saniou.thread.domain.source.SocialConnector {
            override val sourceId = "other-social"
            override val capabilities = ai.saniou.thread.domain.model.social.SocialCapabilities()

            override suspend fun timeline(
                cursor: ai.saniou.thread.domain.model.social.SocialCursor?,
            ): Result<ai.saniou.thread.domain.model.social.SocialTimelinePage> =
                Result.success(ai.saniou.thread.domain.model.social.SocialTimelinePage(emptyList()))

            override suspend fun interact(
                postId: String,
                interaction: SocialInteraction,
                enabled: Boolean,
            ): Result<ai.saniou.thread.domain.model.social.SocialPost> =
                Result.failure(UnsupportedOperationException())
        }

        val result = connector.conversation("post-1")

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message.orEmpty().contains("不支持会话读取"),
            result.exceptionOrNull()?.message.orEmpty(),
        )
    }

    private companion object {
        /**
         * Shape of a real Mastodon `/context` answer: two arrays of full statuses.
         * Kept inline so the contract is readable without a resource round-trip.
         */
        val CONTEXT_JSON = """
            {
              "ancestors": [
                {
                  "id": "ancestor-1",
                  "created_at": "2024-01-01T00:00:00.000Z",
                  "in_reply_to_id": null,
                  "uri": "https://social.example/users/upstream/statuses/1",
                  "url": "https://social.example/@upstream/post-1",
                  "content": "<p>上游正文</p>",
                  "spoiler_text": "",
                  "account": {
                    "id": "acc-upstream",
                    "username": "upstream",
                    "acct": "upstream",
                    "display_name": "上游作者",
                    "avatar": "https://social.example/avatar/upstream.png",
                    "fields": []
                  },
                  "media_attachments": [],
                  "replies_count": 3,
                  "reblogs_count": 0,
                  "favourites_count": 1
                }
              ],
              "descendants": [
                {
                  "id": "reply-1",
                  "created_at": "2024-01-01T00:05:00.000Z",
                  "in_reply_to_id": "post-1",
                  "uri": "https://social.example/users/reply/statuses/1",
                  "url": "https://social.example/@reply/post-1",
                  "content": "<p>回复 1</p>",
                  "spoiler_text": "",
                  "account": {
                    "id": "acc-reply",
                    "username": "reply",
                    "acct": "reply@social.example",
                    "display_name": "回复者",
                    "fields": []
                  },
                  "media_attachments": [
                    {
                      "id": "m-r1",
                      "type": "image",
                      "url": "https://social.example/media/r1.png",
                      "preview_url": "https://social.example/media/r1-preview.png",
                      "description": "回复配图"
                    }
                  ],
                  "replies_count": 0,
                  "reblogs_count": 0,
                  "favourites_count": 2,
                  "favourited": true
                },
                {
                  "id": "reply-2",
                  "created_at": "2024-01-01T00:10:00.000Z",
                  "in_reply_to_id": "reply-1",
                  "uri": "https://social.example/users/reply/statuses/2",
                  "url": "https://social.example/@reply/post-2",
                  "content": "<p>嵌套回复</p>",
                  "spoiler_text": "警示回复",
                  "account": {
                    "id": "acc-reply",
                    "username": "reply",
                    "acct": "reply@social.example",
                    "display_name": "回复者",
                    "fields": []
                  },
                  "media_attachments": [],
                  "replies_count": 0,
                  "reblogs_count": 0,
                  "favourites_count": 0
                }
              ]
            }
        """.trimIndent()
    }
}
