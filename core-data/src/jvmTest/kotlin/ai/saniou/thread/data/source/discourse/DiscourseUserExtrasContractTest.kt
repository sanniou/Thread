package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Contract + mapping coverage for the Discourse profile extras: badges, follower/following
 * lists and invite links. Every fixture mirrors a real Discourse/plugin payload shape.
 */
class DiscourseUserExtrasContractTest {

    @Test
    fun userBadgesAndCatalogMapGrantedAndIconFieldsTolerantly() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/user-badges/alice.json",
                200,
                "discourse/user-badges.json",
            ),
            FixtureExchange(HttpMethod.Get, "/badges.json", 200, "discourse/badges.json"),
        ).use { contract ->
            val connector = contract.userProfileConnector()

            val earned = connector.getUserBadges("alice").getOrThrow()
            val catalog = connector.getBadges().getOrThrow()

            assertEquals(2, earned.size)

            val editor = earned[0]
            assertEquals("3", editor.id)
            assertEquals("Editor", editor.name)
            assertEquals("Edited a post", editor.description)
            assertEquals("pencil", editor.iconUrl)
            assertEquals(
                "https://fixture.thread.test/uploads/badge-editor.png",
                editor.imageUrl,
            )
            assertEquals(1, editor.badgeTypeId)
            assertEquals(4, editor.count)
            assertEquals("Edited a post at least once", editor.longDescription)
            assertEquals(
                Instant.parse("2026-07-16T09:00:00Z"),
                editor.grantedAt,
            )

            // The second grant has no nested badge: the top-level lookup must supply it.
            val welcome = earned[1]
            assertEquals("4", welcome.id)
            assertEquals("Welcome", welcome.name)
            assertEquals("Joined the forum", welcome.description)
            assertEquals(2, welcome.badgeTypeId)
            assertEquals("https://cdn.example/badge-welcome.png", welcome.imageUrl)
            assertNull(welcome.iconUrl)
            assertNull(welcome.count)
            assertNotNull(welcome.grantedAt)

            assertEquals(2, catalog.total)
            assertEquals(2, catalog.badges.size)
            assertEquals(1, catalog.badges[0].badgeTypeId)
            assertNull(catalog.badges[0].count)
            assertNull(catalog.badges[0].grantedAt)
            assertEquals("pencil", catalog.badges[0].iconUrl)
            // badge_type_id is preferred when the response provides it.
            assertEquals(3, catalog.badges[1].badgeTypeId)

            assertEquals(
                mapOf("grouped" to listOf("true")),
                contract.harness.requests[0].queryParameters(),
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun followersAndFollowingUsePluginPathsAndMapUsers() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/follow/followers",
                200,
                "discourse/follow-followers.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/follow/following",
                200,
                "discourse/follow-following.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/follow/followers",
                200,
                "discourse/follow-followers.json",
            ),
        ).use { contract ->
            val connector = contract.userProfileConnector()

            val followers = connector.getFollowers("alice").getOrThrow()
            val following = connector.getFollowing("alice").getOrThrow()
            val beyondFirstPage = connector.getFollowers("alice", page = 2).getOrThrow()

            assertEquals(0, followers.page)
            assertFalse(followers.more)
            assertEquals(2, followers.users.size)
            assertEquals("9", followers.users[0].id)
            assertEquals("alice", followers.users[0].username)
            assertEquals("Alice", followers.users[0].name)
            assertEquals(
                "https://fixture.thread.test/avatar/96/9.png",
                followers.users[0].avatar,
            )
            assertEquals(
                "https://cdn.example/avatar/96/10.png",
                followers.users[1].avatar,
            )
            assertNull(followers.users[0].title)
            assertNull(followers.users[0].bio)

            assertEquals(1, following.users.size)
            assertEquals("carol", following.users.single().username)

            // The plugin endpoint has no pagination; page > 0 must not duplicate page 0.
            assertTrue(beyondFirstPage.users.isEmpty())
            assertEquals(2, beyondFirstPage.page)
            assertFalse(beyondFirstPage.more)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun invitesListCreateAndRevokeUseRealRoutes() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                "discourse/session-current.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/u/alice/invited/pending",
                200,
                "discourse/pending-invites.json",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/invites.json",
                200,
                "discourse/invite-created.json",
            ),
            FixtureExchange(HttpMethod.Delete, "/invites/30.json", 200),
        ).use { contract ->
            val connector = contract.inviteConnector()

            val pending = connector.list().getOrThrow()
            val created = connector.create(
                email = "friend@example.com",
                maxRedemptions = 3,
                expiresAt = Instant.parse("2026-09-01T00:00:00Z"),
            ).getOrThrow()
            connector.revoke("30").getOrThrow()

            assertEquals(2, pending.size)
            val emailed = pending[0]
            assertEquals("21", emailed.id)
            assertEquals("newbie@example.com", emailed.email)
            assertEquals(1, emailed.redeemedCount)
            assertEquals(5, emailed.maxRedemptions)
            assertEquals(Instant.parse("2026-08-01T00:00:00Z"), emailed.expiresAt)
            assertEquals(Instant.parse("2026-07-01T00:00:00Z"), emailed.createdAt)
            assertEquals("https://fixture.thread.test/invites/abc123", emailed.url)

            // No link field: the invite key still yields a usable URL.
            val keyOnly = pending[1]
            assertEquals("22", keyOnly.id)
            assertEquals(2, keyOnly.redeemedCount)
            assertNull(keyOnly.email)
            assertNull(keyOnly.expiresAt)
            assertEquals("https://fixture.thread.test/invites/def456", keyOnly.url)

            assertEquals("30", created.id)
            assertEquals("friend@example.com", created.email)
            assertEquals(0, created.redeemedCount)
            assertEquals(3, created.maxRedemptions)
            assertEquals(
                "https://fixture.thread.test/invites/ghi789",
                created.url,
            )
            assertEquals(Instant.parse("2026-09-01T00:00:00Z"), created.expiresAt)

            val requests = contract.harness.requests
            val body = Json.parseToJsonElement(requests[2].bodyText).jsonObject
            assertEquals("friend@example.com", body["email"]?.jsonPrimitive?.content)
            assertEquals("3", body["max_redemptions_allowed"]?.jsonPrimitive?.content)
            assertEquals("2026-09-01T00:00:00Z", body["expires_at"]?.jsonPrimitive?.content)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun inviteListFailsClearlyWithoutASession() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                body = "{}",
            ),
        ).use { contract ->
            val result = contract.inviteConnector().list()

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("signed-in"))
            contract.harness.assertExhausted()
        }
    }

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.context(): DiscourseConnectorContext = DiscourseConnectorContext(
        api = api,
        sourceId = SOURCE_ID,
        sourceName = SOURCE_NAME,
        baseUrl = "https://fixture.thread.test",
    )

    private fun KtorfitContract.userProfileConnector() = DiscourseUserProfileConnector(context())
    private fun KtorfitContract.inviteConnector() = DiscourseInviteConnector(context())

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
