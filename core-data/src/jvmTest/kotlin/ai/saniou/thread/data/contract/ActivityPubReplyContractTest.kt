package ai.saniou.thread.data.source.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `POST /api/v1/statuses` contract for the ActivityPub adapter.
 *
 * Each case pins the request (method, path, bearer header, form fields) and the
 * parse of the returned status. The failure case proves a non-2xx answer is a real
 * failure carrying the server's own message, and the visibility case proves the
 * account preference is read once per connector, not once per reply.
 */
class ActivityPubReplyContractTest {

    private val token = "test-token"

    private fun connector(engine: MockEngine) = ActivityPubSocialConnector(
        sourceId = "mastodon",
        baseUrl = "https://social.example/",
        accessToken = token,
        client = HttpClient(engine),
    )

    @Test
    fun replyPostsStatusInReplyToIdAndSpoilerText() = runBlocking {
        val requests = mutableListOf<RecordedReplyRequest>()
        val engine = MockEngine { request ->
            // The adapter reads the account's default visibility first; that request
            // carries no form body and is asserted separately.
            if (request.url.encodedPath == "/api/v1/accounts/verify_credentials") {
                respond(
                    content = CREDENTIALS_JSON,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            } else {
                val body = request.body.toByteArray().decodeToString()
                requests += RecordedReplyRequest(
                    method = request.method,
                    path = request.url.encodedPath,
                    authorization = request.headers[HttpHeaders.Authorization],
                    form = parseQueryString(body).formMap(),
                )
                respond(
                    content = REPLY_JSON,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }

        val published = connector(engine).reply(
            postId = "post-1",
            body = "我的回复",
            contentWarning = "剧透",
        ).getOrThrow()

        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/statuses", request.path)
        assertEquals("Bearer $token", request.authorization)
        assertEquals("我的回复", request.form["status"])
        assertEquals("post-1", request.form["in_reply_to_id"])
        assertEquals("剧透", request.form["spoiler_text"])
        assertEquals("private", request.form["visibility"])

        // The server's status is parsed with the timeline DTO, so the reply carries
        // its own id, author, counts and the REPLY_TO edge back to the target.
        assertEquals("reply-9", published.id)
        assertEquals("mastodon", published.sourceId)
        assertEquals("<p>我的回复</p>", published.body)
        assertEquals("post-1", published.replyToId)
        assertEquals("本机用户", published.author.displayName)
        assertEquals(0L, published.interactionCounts[SocialInteraction.REPLY])
        assertEquals("https://social.example/@me/reply-9", published.canonicalUrl)
    }

    @Test
    fun replyOmitsSpoilerTextWhenNoWarningIsGiven() = runBlocking {
        var form: Map<String, String> = emptyMap()
        val engine = MockEngine { request ->
            form = parseQueryString(request.body.toByteArray().decodeToString()).formMap()
            respond(
                content = REPLY_JSON,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        connector(engine).reply(postId = "post-1", body = "没有警告").getOrThrow()

        assertEquals("没有警告", form["status"])
        assertEquals("post-1", form["in_reply_to_id"])
        assertTrue("spoiler_text" !in form, "an absent warning must not send an empty spoiler_text")
    }

    @Test
    fun a422SurfacesTheServerMessage() = runBlocking {
        val engine = MockEngine {
            respond(
                content = "{\"error\":\"Validation failed: Text can't be blank\"}",
                status = HttpStatusCode.UnprocessableEntity,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val result = connector(engine).reply(postId = "post-1", body = "x")

        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue(message.contains("ActivityPub reply failed"), message)
        assertTrue(message.contains("422"), message)
        assertTrue(message.contains("Validation failed: Text can't be blank"), message)
    }

    @Test
    fun theAccountDefaultVisibilityIsReadOnceAndUsedForEveryReply() = runBlocking {
        val paths = mutableListOf<String>()
        val forms = mutableListOf<Map<String, String>>()
        val engine = MockEngine { request ->
            paths += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/api/v1/accounts/verify_credentials" -> respond(
                    content = CREDENTIALS_JSON,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/statuses" -> {
                    forms += parseQueryString(request.body.toByteArray().decodeToString()).formMap()
                    respond(
                        content = REPLY_JSON,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }

                else -> error("unexpected path ${request.url.encodedPath}")
            }
        }
        val connector = connector(engine)

        connector.reply(postId = "post-1", body = "第一条").getOrThrow()
        connector.reply(postId = "post-1", body = "第二条").getOrThrow()

        assertEquals(
            listOf(
                "GET /api/v1/accounts/verify_credentials",
                "POST /api/v1/statuses",
                "POST /api/v1/statuses",
            ),
            paths,
        )
        assertEquals(listOf("private", "private"), forms.map { it["visibility"] })
    }

    @Test
    fun aFailedCredentialsReadDoesNotBlockPublishing() = runBlocking {
        var posted = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/accounts/verify_credentials" -> respond(
                    content = "{\"error\":\"unauthorized\"}",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/statuses" -> {
                    posted += 1
                    respond(
                        content = REPLY_JSON,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }

                else -> error("unexpected path ${request.url.encodedPath}")
            }
        }

        connector(engine).reply(postId = "post-1", body = "回复").getOrThrow()

        assertEquals(1, posted)
    }

    @Test
    fun replyCapabilityIsAdvertisedButShareIsNot() {
        val connector = connector(MockEngine { error("no network expected") })

        assertTrue(SocialInteraction.REPLY in connector.capabilities.interactions)
        assertTrue(SocialInteraction.LIKE in connector.capabilities.interactions)
        assertTrue(SocialInteraction.SHARE !in connector.capabilities.interactions)
    }

    @Test
    fun aBlankBodyIsRefusedBeforeAnyRequest() = runBlocking {
        val engine = MockEngine { error("network must not be used") }

        val result = connector(engine).reply(postId = "post-1", body = "   ")

        assertTrue(result.isFailure)
    }

    private fun io.ktor.http.Parameters.formMap(): Map<String, String> =
        entries().associate { (key, values) -> key to values.firstOrNull().orEmpty() }

    private data class RecordedReplyRequest(
        val method: HttpMethod,
        val path: String,
        val authorization: String?,
        val form: Map<String, String>,
    )

    private companion object {
        /** Shape of a real Mastodon status the create endpoint answers with. */
        val REPLY_JSON = """
            {
              "id": "reply-9",
              "created_at": "2024-01-02T00:00:00.000Z",
              "in_reply_to_id": "post-1",
              "uri": "https://social.example/users/me/statuses/9",
              "url": "https://social.example/@me/reply-9",
              "content": "<p>我的回复</p>",
              "spoiler_text": "",
              "account": {
                "id": "acc-me",
                "username": "me",
                "acct": "me@social.example",
                "display_name": "本机用户",
                "avatar": "https://social.example/avatar/me.png",
                "fields": []
              },
              "media_attachments": [],
              "replies_count": 0,
              "reblogs_count": 0,
              "favourites_count": 0
            }
        """.trimIndent()

        val CREDENTIALS_JSON = """
            {
              "id": "acc-me",
              "username": "me",
              "source": {
                "privacy": "private",
                "sensitive": false
              }
            }
        """.trimIndent()
    }
}
