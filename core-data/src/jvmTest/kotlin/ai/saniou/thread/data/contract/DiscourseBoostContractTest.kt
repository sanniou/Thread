package ai.saniou.thread.data.contract

import ai.saniou.thread.data.paging.InvalidPageToken
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.data.source.discourse.BoostCursorTokens
import ai.saniou.thread.data.source.discourse.DiscourseBoostConnector
import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.forum.BoostMutation
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingKind
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `discourse-boosts` contract coverage.
 *
 * Every path, form field and response shape is pinned against the reference client, which is the
 * only available description of this plugin (it has no public route file here):
 * - `CFluxDo/lib/services/discourse/_posts.dart:465-475` create (`raw`)
 * - `CFluxDo/lib/services/discourse/_posts.dart:477-480` delete
 * - `CFluxDo/lib/services/discourse/_posts.dart:482-486` single boost
 * - `CFluxDo/lib/services/discourse/_posts.dart:488-505` flag (`flag_type_id`, optional `message`)
 * - `CFluxDo/lib/services/discourse/_users.dart:206-219` boosts-given (`before_boost_id`)
 *
 * These fixtures are **hand-written to that shape**: there is no live site in this environment, so
 * the response bodies below are a pinned guess at the plugin serializer, not a captured sample.
 */
class DiscourseBoostContractTest {

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.context(): DiscourseConnectorContext = DiscourseConnectorContext(
        api = api,
        sourceId = "forum",
        sourceName = "Forum",
        baseUrl = CONTRACT_BASE_URL,
    )

    private fun KtorfitContract.boosts(): DiscourseBoostConnector = DiscourseBoostConnector(
        context = context(),
        family = PagingFamily.of("forum", SourceType.DISCOURSE),
    )

    // ---- create ---------------------------------------------------------------

    @Test
    fun createBoostPostsRawAndReturnsTheServerRow() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/discourse-boosts/posts/4242/boosts",
                status = 200,
                body = BOOST_BODY,
            ),
        ).use { contract ->
            val mutation = contract.boosts().createBoost("4242", "补充一句：这条建议我实测有效").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Post.value, request.method)
            assertEquals("/discourse-boosts/posts/4242/boosts", request.path)
            assertEquals("补充一句：这条建议我实测有效", request.formFields()["raw"])
            assertEquals(
                setOf("raw"),
                request.formFields().keys,
                "the plugin reads exactly one form field: ${request.bodyText}",
            )

            val confirmed = assertIs<BoostMutation.Confirmed>(mutation)
            assertEquals("9001", confirmed.boost.id)
            assertEquals("alice", confirmed.boost.authorId)
            assertEquals("Alice", confirmed.boost.authorName)
            assertEquals("<p>补充一句：这条建议我实测有效</p>", confirmed.boost.cooked)
            assertTrue(confirmed.boost.canDelete)
            assertFalse(confirmed.boost.canFlag)
            assertNull(confirmed.boost.userFlagStatus)
            assertEquals(
                "https://fixture.thread.test/user_avatar/alice/48/1.png",
                confirmed.boost.authorAvatarUrl,
                "`{size}` is the server's template placeholder; 48 matches the reader's avatar size",
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun anOkOnlyAcknowledgementIsAcceptedNotFabricated() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/discourse-boosts/posts/4242/boosts",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            val mutation = contract.boosts().createBoost("4242", "hi").getOrThrow()

            assertEquals(
                BoostMutation.Accepted,
                mutation,
                "a body without a boost id carries no row; reporting Confirmed would invent one",
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aRejectedBoostKeepsTheServerErrorsVerbatim() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/discourse-boosts/posts/4242/boosts",
                status = 403,
                body = """{"errors":["您不能对此楼层发送 Boost。"]}""",
            ),
        ).use { contract ->
            val failure = contract.boosts().createBoost("4242", "hi").exceptionOrNull()

            assertNotNull(failure)
            assertEquals("您不能对此楼层发送 Boost。", failure.message)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aMissingPluginRouteIsReportedAsMissingNotAsAnEmptySuccess() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/discourse-boosts/posts/4242/boosts",
                status = 404,
                body = """{"errors":["Not found"]}""",
            ),
        ).use { contract ->
            val failure = contract.boosts().createBoost("4242", "hi").exceptionOrNull()

            assertNotNull(failure)
            assertTrue(
                failure.message.orEmpty().contains("discourse-boosts"),
                "a 404 means the plugin is absent; saying so is the only honest answer: ${failure.message}",
            )
            contract.harness.assertExhausted()
        }
    }

    // ---- delete / read / flag --------------------------------------------------

    @Test
    fun deleteBoostHitsThePluginRouteWithoutABody() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Delete,
                path = "/discourse-boosts/boosts/9001",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            contract.boosts().deleteBoost("9001").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Delete.value, request.method)
            assertEquals("/discourse-boosts/boosts/9001", request.path)
            assertEquals("", request.bodyText, "delete takes no form body")
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun getBoostReadsThePermissionFlagsOfTheCurrentUser() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/boosts/9002",
                status = 200,
                body = FLAGGED_BOOST_BODY,
            ),
        ).use { contract ->
            val boost = contract.boosts().getBoost("9002").getOrThrow()

            assertEquals("9002", boost.id)
            assertEquals("bob", boost.authorId)
            // `name` is absent in the payload: the reader falls back to the username, it does
            // not print an empty author.
            assertEquals("bob", boost.authorName)
            assertTrue(boost.canFlag)
            assertFalse(boost.canDelete)
            assertEquals(1, boost.userFlagStatus)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun flagBoostSendsTheTypeAndOmitsABlankMessage() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/discourse-boosts/boosts/9002/flags",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            contract.boosts().flagBoost("9002", flagTypeId = 7, message = "   ").getOrThrow()

            val fields = contract.harness.requests.single().formFields()
            assertEquals("7", fields["flag_type_id"])
            assertFalse(
                fields.containsKey("message"),
                "the reference client omits an empty message instead of sending \"\": $fields",
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun flagBoostSendsTheMessageWhenThereIsOne() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/discourse-boosts/boosts/9002/flags",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            contract.boosts().flagBoost("9002", flagTypeId = 7, message = " 重复内容 ").getOrThrow()

            val fields = contract.harness.requests.single().formFields()
            assertEquals("7", fields["flag_type_id"])
            assertEquals("重复内容", fields["message"], "the message is trimmed, not sent raw")
            contract.harness.assertExhausted()
        }
    }

    // ---- boosts-given cursor ---------------------------------------------------

    @Test
    fun theFirstPageOmitsTheCursorAndReadsTheBoostsArray() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/users/alice/boosts-given.json",
                status = 200,
                body = userBoostsBody(count = 2, firstId = 20),
            ),
        ).use { contract ->
            val tokens = BoostCursorTokens(
                family = PagingFamily.of("forum", SourceType.DISCOURSE),
                username = "alice",
            )
            val page = contract.boosts().getUserBoosts("alice", tokens.request()).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(
                emptyMap(),
                request.queryParameters(),
                "the newest page asks for no cursor at all",
            )
            assertEquals(2, page.items.size)
            assertEquals("20", page.items.first().id)
            assertEquals(
                "alice",
                page.items.first().authorId,
                "`boosts-given` rows carry no `user` slot; the path's username is the author",
            )
            assertNull(page.next, "a short page is the end of the list")
            assertFalse(page.hasMore)
            assertNull(page.previous, "the surface is forward-only")
            assertNull(page.totalItems, "the server reports no totals; none are invented")
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aFullPageExposesTheLastBoostIdAsAnOpaqueCursor() = runBlocking {
        val tokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )
        assertEquals(20, tokens.pageSize)

        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/users/alice/boosts-given.json",
                status = 200,
                body = userBoostsBody(count = tokens.pageSize, firstId = 100),
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/users/alice/boosts-given.json",
                status = 200,
                body = userBoostsBody(count = 3, firstId = 40),
            ),
        ).use { contract ->
            val connector = contract.boosts()
            val first = connector.getUserBoosts("alice", tokens.request()).getOrThrow()
            val next = assertNotNull(first.next, "a full page leaves room for more")
            assertTrue(first.hasMore)

            val second = connector.getUserBoosts(
                "alice",
                tokens.request().copy(anchor = PageAnchor.After(next)),
            ).getOrThrow()

            val secondRequest = contract.harness.requests[1]
            assertEquals(
                // The 20th row of the first page is boost id 81 (100 down to 81).
                mapOf("before_boost_id" to listOf("81")),
                secondRequest.queryParameters(),
                "the cursor is the last row's boost id, not a page number",
            )
            assertEquals(3, second.items.size)
            assertNull(second.next)

            // The token is opaque: it must not read as a bare number the UI could increment.
            assertFalse(
                next.value == "81",
                "the cursor must travel inside the token envelope, not as the raw id",
            )
            val envelope = ai.saniou.thread.data.paging.PageTokenCodec.decode(
                raw = next.value,
                expectedSource = "forum",
                expectedSurface = PagingSurfaces.BOOSTS,
                expectedQuery = tokens.request().queryFingerprint,
            )
            assertEquals(PagingKind.CURSOR, envelope.kind)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aDroppedRowDoesNotEndTheWalkEarly() = runBlocking {
        // 服务端回了满页 20 行，但其中一行没有 id（无法寻址，映射时被丢掉）。
        // 若用"映射后 19 行"判断满页，游标就不会产生，用户后面 80 条 Boost 全部静默丢失。
        val tokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/users/alice/boosts-given.json",
                status = 200,
                body = userBoostsBodyWithUnaddressableRow(count = tokens.pageSize, firstId = 100),
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/users/alice/boosts-given.json",
                status = 200,
                body = userBoostsBody(count = 3, firstId = 40),
            ),
        ).use { contract ->
            val connector = contract.boosts()
            val first = connector.getUserBoosts("alice", tokens.request()).getOrThrow()

            assertEquals(tokens.pageSize - 1, first.items.size, "the unaddressable row is dropped")
            val next = assertNotNull(
                first.next,
                "a full server page still means more, even when one row was unusable",
            )

            val second = connector.getUserBoosts(
                "alice",
                tokens.request().copy(anchor = PageAnchor.After(next)),
            ).getOrThrow()

            // The cursor is the last row that actually has an id (82, since 81 is the
            // unusable one). Asking for `before_boost_id=82` re-reads 81 — which is dropped
            // again — and never skips a row the reader could have seen. Ending the walk
            // instead would lose every boost after this page.
            assertEquals(
                mapOf("before_boost_id" to listOf("82")),
                contract.harness.requests[1].queryParameters(),
            )
            assertEquals(3, second.items.size)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun anotherUsersCursorIsStaleNotReused() {
        val aliceTokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )
        val bobTokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "bob",
        )
        val alicePage = aliceTokens.page(
            List(aliceTokens.pageSize) { index ->
                ai.saniou.thread.domain.model.forum.PostBoost(
                    id = (100 - index).toString(),
                    cooked = "<p>x</p>",
                    authorId = "alice",
                    authorName = "alice",
                )
            },
        )
        val aliceToken = assertNotNull(alicePage.next)

        // Same token value, different user: the fingerprint no longer matches.
        assertFailsWith<StalePageToken> {
            bobTokens.cursorOf(
                bobTokens.request().copy(anchor = PageAnchor.After(aliceToken)),
            )
        }
        // And the owner still accepts it.
        assertEquals(
            "81",
            aliceTokens.cursorOf(aliceTokens.request().copy(anchor = PageAnchor.After(aliceToken))),
        )
    }

    @Test
    fun anotherSitesCursorIsStaleNotReused() {
        val here = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )
        val elsewhere = BoostCursorTokens(
            family = PagingFamily.of("other-forum", SourceType.DISCOURSE),
            username = "alice",
        )
        val token = assertNotNull(
            here.page(
                List(here.pageSize) { index ->
                    ai.saniou.thread.domain.model.forum.PostBoost(
                        id = (50 - index).toString(),
                        cooked = "<p>x</p>",
                        authorId = "alice",
                        authorName = "alice",
                    )
                },
            ).next,
        )

        // A token minted by another instance source is not "stale for this query", it is
        // foreign: the codec rejects the source before it ever compares fingerprints.
        assertFailsWith<InvalidPageToken> {
            elsewhere.cursorOf(elsewhere.request().copy(anchor = PageAnchor.After(token)))
        }
    }

    @Test
    fun aTamperedCursorIsRejected() {
        val tokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )

        assertFailsWith<InvalidPageToken> {
            tokens.cursorOf(
                tokens.request().copy(
                    anchor = PageAnchor.After(ai.saniou.thread.domain.paging.PageToken("81")),
                ),
            )
        }
    }

    @Test
    fun theSurfaceRefusesBackwardAndJumpAnchors() {
        val tokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )

        assertFailsWith<IllegalArgumentException> {
            tokens.cursorOf(tokens.request().copy(anchor = PageAnchor.Index(2)))
        }
        val forward = assertNotNull(
            tokens.page(
                List(tokens.pageSize) { index ->
                    ai.saniou.thread.domain.model.forum.PostBoost(
                        id = (10 - index).toString(),
                        cooked = "<p>x</p>",
                        authorId = "alice",
                        authorName = "alice",
                    )
                },
            ).next,
        )
        assertFailsWith<IllegalArgumentException> {
            tokens.cursorOf(tokens.request().copy(anchor = PageAnchor.Before(forward)))
        }
    }

    @Test
    fun theAdapterRejectsARequestBuiltForAnotherQuery() {
        val tokens = BoostCursorTokens(
            family = PagingFamily.of("forum", SourceType.DISCOURSE),
            username = "alice",
        )

        assertFailsWith<StalePageToken> {
            tokens.cursorOf(
                PageRequest(
                    anchor = PageAnchor.Start,
                    limit = tokens.pageSize,
                    queryFingerprint = "not-the-boosts-fingerprint",
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            tokens.cursorOf(tokens.request().copy(limit = 5))
        }
    }

    private companion object {
        /** `BoostSerializer` shape per `CFluxDo/lib/models/topic.dart:1495-1553`. */
        const val BOOST_BODY = """
{
  "id": 9001,
  "cooked": "<p>补充一句：这条建议我实测有效</p>",
  "can_delete": true,
  "can_flag": false,
  "user": {
    "id": 12,
    "username": "alice",
    "name": "Alice",
    "avatar_template": "/user_avatar/alice/{size}/1.png"
  }
}
"""

        /** A boost the reader already flagged: `user_flag_status` is reported, not guessed. */
        const val FLAGGED_BOOST_BODY = """
{
  "id": 9002,
  "cooked": "<p>重复内容</p>",
  "can_delete": false,
  "can_flag": true,
  "user_flag_status": 1,
  "available_flags": ["spam"],
  "user": {
    "id": 13,
    "username": "bob",
    "avatar_template": "/user_avatar/bob/{size}/2.png"
  }
}
"""

        /**
         * A full page where the **last** row carries no id, so it cannot be addressed and the
         * mapper drops it. The cursor must still advance.
         */
        fun userBoostsBodyWithUnaddressableRow(count: Int, firstId: Int): String = buildString {
            append("""{"boosts":[""")
            repeat(count) { index ->
                if (index > 0) append(',')
                val idLine = if (index == count - 1) "" else """"id": ${firstId - index},"""
                append(
                    """
{
  $idLine
  "cooked": "<p>boost ${firstId - index}</p>",
  "can_delete": true,
  "can_flag": false,
  "post_id": 4242
}
""".trimIndent(),
                )
            }
            append("]}")
        }

        /** `boosts-given` rows: `UserBoost` in the reference client has no `user` slot. */
        fun userBoostsBody(count: Int, firstId: Int): String = buildString {
            append("""{"boosts":[""")
            repeat(count) { index ->
                if (index > 0) append(',')
                append(
                    """
{
  "id": ${firstId - index},
  "cooked": "<p>boost ${firstId - index}</p>",
  "can_delete": true,
  "can_flag": false,
  "post_id": 4242
}
""".trimIndent(),
                )
            }
            append("]}")
        }
    }
}
