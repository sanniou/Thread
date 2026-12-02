package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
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

    private fun socialRepository(db: TestDb) = SocialRepositoryImpl(
        db = db.database,
        client = HttpClient(MockEngine { error("network must not be used") }),
    )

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
