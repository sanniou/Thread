package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SocialRepositoryImplTest {
    @Test
    fun sourceUpsertPersistsTrimmedBaseUrlTokenAndObservableProjection() = runBlocking {
        TestDb().use { db ->
            val repository = socialRepository(db)

            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test/"),
                accessToken = "token-1",
            )

            val source = repository.getSources().single()
            assertEquals("mastodon", source.id)
            assertEquals("Mastodon", source.displayName)
            assertEquals("https://social.test", source.baseUrl)
            assertTrue(source.enabled)
            assertEquals(source, repository.observeSources().first().single())
            assertEquals(
                "token-1",
                db.database.keyValueQueries.getKeyValue("social_access_token_mastodon").executeAsOne().content,
            )

            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon Renamed", "https://social.test", enabled = false),
                accessToken = " ",
            )

            assertEquals("Mastodon Renamed", repository.getSources().single().displayName)
            assertEquals(false, repository.getSources().single().enabled)
            assertTrue(db.database.keyValueQueries.getKeyValue("social_access_token_mastodon").executeAsOneOrNull() == null)
        }
    }

    @Test
    fun cachedPostsRespectSourceFiltersAndDisablingSources() = runBlocking {
        TestDb().use { db ->
            val repository = socialRepository(db)
            repository.upsertSource(SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"))
            repository.upsertSource(
                SocialSourceDescriptor("bsky", "Bluesky", "https://bsky.test", enabled = false),
            )
            insertPost(db, "mastodon", "p1", "first", createdAt = 10)
            insertPost(db, "mastodon", "p2", "second", createdAt = 20)
            insertPost(db, "bsky", "p3", "third", createdAt = 30)

            assertEquals(listOf("p2", "p1"), repository.getCachedPosts().map { it.id })
            assertEquals(listOf("p2"), repository.getCachedPosts(limit = 1).map { it.id })
            assertEquals(
                listOf("p2", "p1"),
                repository.getCachedPosts(sourceIds = setOf("mastodon"), limit = 10, offset = 0).map { it.id },
            )
            assertEquals(listOf("p3"), repository.getCachedPosts(sourceIds = setOf("bsky")).map { it.id })
            assertEquals("first", assertNotNull(repository.getPost("mastodon", "p1")).body)
            assertNull(repository.getPost("mastodon", "missing"))
        }
    }

    @Test
    fun changingBaseUrlDropsCachedPostsAndRemoveSourceDeletesRegistration() = runBlocking {
        TestDb().use { db ->
            val repository = socialRepository(db)
            repository.upsertSource(SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"))
            insertPost(db, "mastodon", "p1", "first", createdAt = 10)

            repository.upsertSource(SocialSourceDescriptor("mastodon", "Mastodon", "https://moved.test"))

            assertNull(repository.getPost("mastodon", "p1"))
            assertEquals("https://moved.test", repository.getSources().single().baseUrl)

            repository.removeSource("mastodon")
            assertTrue(repository.getSources().isEmpty())
            assertNull(db.database.keyValueQueries.getKeyValue("social_access_token_mastodon").executeAsOneOrNull())
        }
    }

    @Test
    fun refreshWithoutAccessTokenReportsFailureWithoutNetwork() = runBlocking {
        TestDb().use { db ->
            val repository = socialRepository(db)
            repository.upsertSource(SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"))

            val report = repository.refresh(direction = CursorDirection.NEWER)

            assertTrue(report.refreshedSourceIds.isEmpty())
            assertTrue(report.failures.getValue("mastodon").contains("requires an access token"))
        }
    }

    @Test
    fun interactForUnknownSourceFailsWithoutNetwork() = runBlocking {
        TestDb().use { db ->
            val repository = socialRepository(db)

            val result = repository.interact(
                sourceId = "missing",
                postId = "p1",
                interaction = ai.saniou.thread.domain.model.social.SocialInteraction.LIKE,
                enabled = true,
            )

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Social source not found"))
        }
    }

    @Test
    fun conversationPersistsBothSidesOfTheContextAndKeepsTimelineCursors() = runBlocking {
        TestDb().use { db ->
            val requested = mutableListOf<String>()
            val repository = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(
                    MockEngine { request ->
                        requested += request.url.encodedPath
                        respond(
                            content = CONTEXT_JSON,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                ),
            )
            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon", "https://social.test"),
                accessToken = "token-1",
            )

            val conversation = repository.conversation("mastodon", "post-1").getOrThrow()

            assertEquals(listOf("/api/v1/statuses/post-1/context"), requested)
            assertEquals("post-1", conversation.postId)
            assertEquals(listOf("ancestor-1"), conversation.ancestors.map { it.id })
            assertEquals(listOf("reply-2", "reply-1"), conversation.descendants.map { it.id })

            // Both sides are now real cache rows under that source (body kept as served).
            assertEquals("<p>回复 1</p>", assertNotNull(repository.getPost("mastodon", "reply-1")).body)
            assertEquals("<p>上游正文</p>", assertNotNull(repository.getPost("mastodon", "ancestor-1")).body)
            // Oldest first, and only direct replies of the requested parent.
            assertEquals(
                listOf("reply-1"),
                repository.getReplies("mastodon", "post-1").map { it.id },
            )
            assertEquals(
                listOf("reply-2"),
                repository.getReplies("mastodon", "reply-1").map { it.id },
            )
            // A conversation read is not a timeline sync: no cursor was advanced.
            assertNull(
                db.database.socialQueries.getSocialCursor("mastodon").executeAsOneOrNull()?.newerCursor,
            )
            assertNull(
                db.database.socialQueries.getSocialSource("mastodon").executeAsOneOrNull()?.lastSyncAt,
            )
        }
    }

    @Test
    fun conversationFailsForAnUnknownSourceWithoutNetwork() = runBlocking {
        TestDb().use { db ->
            val result = SocialRepositoryImpl(
                db = db.database,
                client = HttpClient(MockEngine { error("network must not be used") }),
            ).conversation("missing", "post-1")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Social source not found"))
        }
    }

    private fun socialRepository(db: TestDb) = SocialRepositoryImpl(
        db = db.database,
        client = HttpClient(MockEngine { error("network must not be used") }),
    )

    private companion object {
        /** Descendants arrive newest-first, exactly as the server sorts them. */
        val CONTEXT_JSON = """
            {
              "ancestors": [
                {
                  "id": "ancestor-1",
                  "created_at": "2024-01-01T00:00:00.000Z",
                  "content": "<p>上游正文</p>",
                  "account": { "id": "acc-1", "username": "upstream", "display_name": "上游作者" }
                }
              ],
              "descendants": [
                {
                  "id": "reply-2",
                  "created_at": "2024-01-01T00:10:00.000Z",
                  "in_reply_to_id": "reply-1",
                  "content": "<p>回复 2</p>",
                  "account": { "id": "acc-2", "username": "reply", "display_name": "回复者" }
                },
                {
                  "id": "reply-1",
                  "created_at": "2024-01-01T00:05:00.000Z",
                  "in_reply_to_id": "post-1",
                  "content": "<p>回复 1</p>",
                  "account": { "id": "acc-2", "username": "reply", "display_name": "回复者" }
                }
              ]
            }
        """.trimIndent()
    }

    private suspend fun insertPost(
        db: TestDb,
        sourceId: String,
        id: String,
        body: String,
        createdAt: Long,
    ) {
        db.database.socialQueries.upsertSocialPost(
            id = id,
            sourceId = sourceId,
            authorId = "author",
            authorName = "Author",
            authorHandle = null,
            authorAvatarUrl = null,
            authorVerified = 0,
            body = body,
            createdAt = createdAt,
            contentWarning = null,
            mediaJson = "[]",
            interactionCountsJson = "{}",
            permittedInteractionsJson = "[]",
            activeInteractionsJson = "[]",
            canonicalUrl = null,
            replyToId = null,
            repostOfId = null,
        )
    }
}
