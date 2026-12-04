package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.SocialRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.v2.social.SocialSourceDraftV2
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The source-management adapter over the real `SocialRepositoryImpl` and an
 * in-memory SQLite database: the token-preserving edit and the delete/toggle
 * semantics are the repository's, not a fake's.
 */
class SocialSourceManagementIntegrationTest {

    private class Harness : AutoCloseable {
        private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val database: Database
        val repository: SocialRepositoryImpl

        init {
            Database.Schema.synchronous().create(driver)
            database = createDatabase(driver)
            repository = SocialRepositoryImpl(
                db = database,
                client = HttpClient(MockEngine { error("network must not be used") }),
            )
        }

        fun token(sourceId: String): String? =
            database.keyValueQueries.getKeyValue("social_access_token_$sourceId")
                .executeAsOneOrNull()
                ?.content

        override fun close() = driver.close()
    }

    @Test
    fun adapterAddEditToggleAndRemovePreserveTheRealStoredToken() = runBlocking {
        Harness().use { harness ->
            val dependencies = DomainSocialDependenciesV2(
                socialRepository = harness.repository,
                nowMs = { 1_700_100_000_123L },
            )

            val added = dependencies.saveSource(
                SocialSourceDraftV2(
                    displayName = " Mastodon ",
                    baseUrl = "https://social.test/",
                    accessToken = " token-1 ",
                ),
            ).getOrThrow()

            assertEquals("social-test", added.id)
            assertEquals("Mastodon", added.name)
            assertEquals("https://social.test", added.baseUrl)
            assertEquals("token-1", harness.token("social-test"))

            // A blank token on edit must reach the repository as null, not "".
            val edited = dependencies.saveSource(
                SocialSourceDraftV2(
                    id = "social-test",
                    displayName = "Renamed",
                    baseUrl = "https://social.test",
                    accessToken = "",
                ),
            ).getOrThrow()
            assertEquals("Renamed", edited.name)
            assertEquals("token-1", harness.token("social-test"))

            harness.database.socialQueries.upsertSocialPost(
                id = "p1",
                sourceId = "social-test",
                authorId = "author",
                authorName = "Author",
                authorHandle = null,
                authorAvatarUrl = null,
                authorVerified = 0,
                body = "cached",
                createdAt = 10,
                contentWarning = null,
                mediaJson = "[]",
                interactionCountsJson = "{}",
                permittedInteractionsJson = "[]",
                activeInteractionsJson = "[]",
                canonicalUrl = null,
                replyToId = null,
                repostOfId = null,
            )

            // Changing the server clears that source's cache but keeps the token.
            dependencies.saveSource(
                SocialSourceDraftV2(
                    id = "social-test",
                    displayName = "Renamed",
                    baseUrl = "https://moved.test",
                    accessToken = "",
                ),
            ).getOrThrow()
            assertNull(harness.repository.getPost("social-test", "p1"))
            assertEquals("token-1", harness.token("social-test"))

            dependencies.setSourceEnabled("social-test", false).getOrThrow()
            assertFalse(harness.repository.getSources().single().enabled)
            assertEquals("token-1", harness.token("social-test"))

            dependencies.removeSource("social-test").getOrThrow()
            assertTrue(harness.repository.getSources().isEmpty())
            assertNull(harness.token("social-test"))
        }
    }
}
