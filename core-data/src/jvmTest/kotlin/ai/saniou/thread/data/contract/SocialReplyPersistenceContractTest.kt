package ai.saniou.thread.data.contract

import ai.saniou.thread.data.repository.SocialRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reply persistence contract at the repository boundary: the connector's status is
 * written with its `REPLY_TO` edge and nothing else moves, while a rejected reply
 * writes nothing at all.
 */
class SocialReplyPersistenceContractTest {

    @Test
    fun aPublishedReplyIsPersistedWithItsReplyEdgeAndNoCursorMove() = runBlocking {
        TestDb().use { db ->
            val repository = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(
                    MockEngine { request ->
                        when (request.url.encodedPath) {
                            "/api/v1/accounts/verify_credentials" -> respond(
                                content = CREDENTIALS_JSON,
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )

                            "/api/v1/statuses" -> respond(
                                content = REPLY_JSON,
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )

                            else -> error("unexpected ${request.url.encodedPath}")
                        }
                    },
                ),
            )
            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"),
                accessToken = "token-1",
            )

            val published = repository.reply("mastodon", "post-1", "我的回复", "剧透").getOrThrow()

            assertEquals("reply-9", published.id)
            assertEquals("mastodon", published.sourceId)
            assertEquals("post-1", published.replyToId)

            // Real cache rows: the reply itself and its direct-reply read.
            val cached = assertNotNull(repository.getPost("mastodon", "reply-9"))
            assertEquals("<p>我的回复</p>", cached.body)
            assertEquals("post-1", cached.replyToId)
            assertEquals(listOf("reply-9"), repository.getReplies("mastodon", "post-1").map { it.id })

            // Authoring is not a sync: no cursor and no last-sync stamp.
            assertNull(
                db.database.socialQueries.getSocialCursor("mastodon").executeAsOneOrNull()?.newerCursor,
            )
            assertNull(
                db.database.socialQueries.getSocialSource("mastodon").executeAsOneOrNull()?.lastSyncAt,
            )
        }
    }

    @Test
    fun a422PersistsNothingAtAll() = runBlocking {
        TestDb().use { db ->
            val requests = mutableListOf<String>()
            val repository = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(
                    MockEngine { request ->
                        requests += request.url.encodedPath
                        when (request.url.encodedPath) {
                            "/api/v1/accounts/verify_credentials" -> respond(
                                content = CREDENTIALS_JSON,
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )

                            "/api/v1/statuses" -> respond(
                                content = "{\"error\":\"Validation failed: Text can't be blank\"}",
                                status = HttpStatusCode.UnprocessableEntity,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )

                            else -> error("unexpected ${request.url.encodedPath}")
                        }
                    },
                ),
            )
            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"),
                accessToken = "token-1",
            )

            val result = repository.reply("mastodon", "post-1", "被拒绝的回复")

            assertTrue(result.isFailure)
            assertTrue(
                result.exceptionOrNull()?.message.orEmpty()
                    .contains("Validation failed: Text can't be blank"),
            )
            assertEquals("/api/v1/statuses", requests.last())
            // Nothing was written: no post row, no reply edge.
            assertNull(repository.getPost("mastodon", "reply-9"))
            assertTrue(repository.getReplies("mastodon", "post-1").isEmpty())
        }
    }

    @Test
    fun anUnknownSourceFailsWithoutAnyNetworkCall() = runBlocking {
        TestDb().use { db ->
            val repository = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(MockEngine { error("network must not be used") }),
            )

            val result = repository.reply("missing", "post-1", "回复")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Social source not found"))
        }
    }

    @Test
    fun capabilitiesAreReadLocallyFromTheAdapterDeclaration() = runBlocking {
        TestDb().use { db ->
            val repository = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(MockEngine { error("network must not be used") }),
            )
            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"),
                accessToken = "token-1",
            )

            val capabilities = repository.capabilities("mastodon").getOrThrow()

            assertTrue(SocialInteraction.REPLY in capabilities.interactions)
            assertTrue(SocialInteraction.SHARE !in capabilities.interactions)
            assertTrue(capabilities.supportsContentWarnings)
        }
    }

    @Test
    fun theFormBodyCarriesStatusAndReplyTarget() = runBlocking {
        TestDb().use { db ->
            var form: Map<String, String> = emptyMap()
            val repository = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(
                    MockEngine { request ->
                        when (request.url.encodedPath) {
                            "/api/v1/accounts/verify_credentials" -> respond(
                                content = CREDENTIALS_JSON,
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )

                            "/api/v1/statuses" -> {
                                form = parseQueryString(request.body.toByteArray().decodeToString()).formMap()
                                respond(
                                    content = REPLY_JSON,
                                    status = HttpStatusCode.OK,
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            }

                            else -> error("unexpected ${request.url.encodedPath}")
                        }
                    },
                ),
            )
            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"),
                accessToken = "token-1",
            )

            repository.reply("mastodon", "post-1", "正文", "警告").getOrThrow()

            assertEquals("正文", form["status"])
            assertEquals("post-1", form["in_reply_to_id"])
            assertEquals("警告", form["spoiler_text"])
        }
    }

    private fun io.ktor.http.Parameters.formMap(): Map<String, String> =
        entries().associate { (key, values) -> key to values.firstOrNull().orEmpty() }

    private companion object {
        val CREDENTIALS_JSON = """
            {
              "id": "acc-me",
              "username": "me",
              "source": { "privacy": "public", "sensitive": false }
            }
        """.trimIndent()

        val REPLY_JSON = """
            {
              "id": "reply-9",
              "created_at": "2024-01-02T00:00:00.000Z",
              "in_reply_to_id": "post-1",
              "uri": "https://social.test/users/me/statuses/9",
              "url": "https://social.test/@me/reply-9",
              "content": "<p>我的回复</p>",
              "spoiler_text": "剧透",
              "account": {
                "id": "acc-me",
                "username": "me",
                "acct": "me",
                "display_name": "本机用户",
                "fields": []
              },
              "media_attachments": [],
              "replies_count": 0,
              "reblogs_count": 0,
              "favourites_count": 0
            }
        """.trimIndent()
    }
}
