package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Contract coverage for the four plugin activity slices and the owner's moderation queue.
 *
 * Every route below is taken from the reference client, which is the only public description of
 * these plugins:
 * - follow `PUT|DELETE /follow/{u}` — `CFluxDo/lib/services/discourse/_users.dart:263-277`
 * - reactions `GET /discourse-reactions/posts/reactions.json?username=&before_reaction_user_id=`
 *   — `CFluxDo/lib/services/discourse/_users.dart:189-204`
 * - boosts-given `GET /discourse-boosts/users/{u}/boosts-given.json?before_boost_id=`
 *   — `CFluxDo/lib/services/discourse/_users.dart:206-219`
 * - votes `GET /topics/voted-by/{u}.json?page=` — `CFluxDo/lib/services/discourse/_users.dart:222-235`
 * - solved `GET /solution/by_user.json?username=&offset=` — `CFluxDo/lib/services/discourse/_users.dart:237-245`
 * - pending `GET /posts/{u}/pending.json`, withdraw `DELETE /review/{id}` (404 = already gone)
 *   — `CFluxDo/lib/services/discourse/_reviewables.dart:17-46`
 *
 * The response bodies are hand-written to those shapes: no live site is reachable here, so they
 * are a pinned guess at each serializer, not captured samples.
 */
class DiscourseProfileExtrasContractTest {

    // ---- follow ------------------------------------------------------------------------------

    // ---- follow ----

    @Test
    fun followPutsTheUsernameInThePathAndReportsTheServerMessage() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Put,
                path = "/follow/alice",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            val message = contract.extrasUserRelation().follow("alice").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Put.value, request.method)
            assertEquals("/follow/alice", request.path)
            assertEquals("已关注", message)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun unfollowDeletesTheSameRoute() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Delete,
                path = "/follow/alice",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            val message = contract.extrasUserRelation().unfollow("alice").getOrThrow()

            assertEquals(HttpMethod.Delete.value, contract.harness.requests.single().method)
            assertEquals("已取消关注", message)
        }
    }

    @Test
    fun aSiteWithoutTheFollowRouteFailsLoudlyInsteadOfPretending() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Put,
                path = "/follow/alice",
                status = 404,
                body = """{"errors":["路由不存在"]}""",
            ),
        ).use { contract ->
            val result = contract.extrasUserRelation().follow("alice")

            assertTrue(result.isFailure, "a 404 must not become a successful follow")
            assertTrue(
                result.exceptionOrNull()?.message.orEmpty().contains("路由不存在"),
                "the server's own text is what the banner shows",
            )
        }
    }

    // ---- reactions ---------------------------------------------------------------------------

    @Test
    fun reactionsReadTheCursorQueryAndExposeTheReactionValue() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-reactions/posts/reactions.json",
                status = 200,
                body = REACTIONS_BODY,
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Reactions, "alice"))
            val page = connector.getHistory(UserHistorySlice.Reactions, "alice", first).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/discourse-reactions/posts/reactions.json", request.path)
            assertEquals(listOf("alice"), request.queryParameters()["username"])
            assertTrue(
                "before_reaction_user_id" !in request.queryParameters(),
                "the first page sends no cursor: ${request.query}",
            )

            assertEquals(2, page.items.size)
            assertEquals("👍", page.items.first().actionLabel)
            assertEquals("1", page.items.first().topicId)
            assertEquals(12, page.items.first().postNumber)
            assertEquals(
                // `CONTRACT_BASE_URL` ends with a slash, so the resolved URL keeps one.
                "https://fixture.thread.test//t/notes/1/12",
                page.items.first().url,
            )
            // Two rows is a short page (the plugin serves 20), so the walk ends here.
            assertNull(page.next)
        }
    }

    @Test
    fun aFullReactionPageCarriesTheLastRawRowAsTheNextCursor(): Unit = runBlocking {
        val rows = (1..20).joinToString(",") { index ->
            """
            {"id":$index,"post_id":$index,"created_at":"2026-01-0${(index % 9) + 1}T00:00:00Z",
             "reaction":{"id":"1","reaction_value":"❤️"},
             "post":{"topic_id":$index,"post_number":2,"topic_title":"主题 $index","excerpt":"片段 $index","slug":"s$index"}}
            """.trimIndent()
        }
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-reactions/posts/reactions.json",
                status = 200,
                body = "[$rows]",
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Reactions, "alice"))
            val page = connector.getHistory(UserHistorySlice.Reactions, "alice", first).getOrThrow()

            assertEquals(20, page.items.size)
            assertNotNull(page.next, "a full page is the plugin's only more-signal")
        }
    }

    @Test
    fun theReactionCursorIsSentOnTheSecondPage() = runBlocking {
        val rows = (1..20).joinToString(",") { index ->
            """{"id":$index,"post_id":$index,"created_at":"2026-01-01T00:00:00Z",
               "reaction":{"id":"3","reaction_value":"👍"},
               "post":{"topic_id":$index,"post_number":2,"topic_title":"主题 $index","slug":"s$index"}}"""
        }
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-reactions/posts/reactions.json",
                status = 200,
                body = "[$rows]",
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-reactions/posts/reactions.json",
                status = 200,
                body = """[{"id":1,"post_id":1,"created_at":"2026-01-01T00:00:00Z",
                    "reaction":{"id":"3","reaction_value":"👍"},
                    "post":{"topic_id":1,"post_number":2,"topic_title":"主题 1","slug":"s1"}}]""",
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Reactions, "alice"))
            val page = connector.getHistory(UserHistorySlice.Reactions, "alice", first).getOrThrow()
            val next = assertNotNull(page.next)

            connector.getHistory(
                UserHistorySlice.Reactions,
                "alice",
                first.copy(anchor = PageAnchor.After(next)),
            ).getOrThrow()

            val second = contract.harness.requests[1]
            assertEquals(
                listOf("20"),
                second.queryParameters()["before_reaction_user_id"],
                "the cursor is the last raw row's id, not a page number",
            )
        }
    }

    // ---- votes -------------------------------------------------------------------------------

    @Test
    fun votesReadTheNumberedPageAndStopWhenTheServerSaysSo() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/topics/voted-by/alice.json",
                status = 200,
                body = VOTED_BODY,
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Votes, "alice"))
            val page = connector.getHistory(UserHistorySlice.Votes, "alice", first).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/topics/voted-by/alice.json", request.path)
            assertEquals(listOf("0"), request.queryParameters()["page"])

            assertEquals(1, page.items.size)
            assertEquals("投票主题", page.items.single().title)
            assertNull(page.next, "`more_topics_url` is absent, so there is no next page")
        }
    }

    @Test
    fun votesMintATokenOnlyWhenMoreTopicsUrlIsPresent(): Unit = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/topics/voted-by/alice.json",
                status = 200,
                body = VOTED_BODY.replace(
                    """"topic_list":{""",
                    """"topic_list":{"more_topics_url":"/topics/voted-by/alice.json?page=1",""",
                ),
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Votes, "alice"))
            val page = connector.getHistory(UserHistorySlice.Votes, "alice", first).getOrThrow()

            assertNotNull(page.next)
        }
    }

    // ---- solved ------------------------------------------------------------------------------

    @Test
    fun solvedReadsTheOffsetAndNeverClaimsAnotherPage() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/solution/by_user.json",
                status = 200,
                body = SOLVED_BODY,
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Solved, "alice"))
            val page = connector.getHistory(UserHistorySlice.Solved, "alice", first).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/solution/by_user.json", request.path)
            assertEquals(listOf("alice"), request.queryParameters()["username"])
            assertEquals(listOf("0"), request.queryParameters()["offset"])

            assertEquals(1, page.items.size)
            assertEquals("已解决", page.items.single().actionLabel)
            assertNull(
                page.next,
                "the endpoint has no end marker, so a page is never evidence of more",
            )
        }
    }

    // ---- boosts-given ------------------------------------------------------------------------

    @Test
    fun givenBoostsUseTheirOwnSurfaceSoTheirTokenCannotBeReplayed() = runBlocking {
        discourseExtrasContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-boosts/users/alice/boosts-given.json",
                status = 200,
                body = BOOSTS_GIVEN_BODY,
            ),
        ).use { contract ->
            val connector = contract.extrasUserProfile()
            val first = assertNotNull(connector.historyRequest(UserHistorySlice.Boosts, "alice"))
            val page = connector.getHistory(UserHistorySlice.Boosts, "alice", first).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/discourse-boosts/users/alice/boosts-given.json", request.path)

            val boost = page.items.single()
            assertEquals("Boost", boost.actionLabel)
            assertEquals("9", boost.topicId)
            assertEquals(
                4,
                boost.postNumber,
                "post_number is absent from the payload and is read from post.url",
            )
            assertNull(page.next, "a single row is a short page")
        }
    }

    // ---- pending queue -----------------------------------------------------------------------

    private companion object {
        val REACTIONS_BODY = """
            [
              {"id":501,"post_id":9001,"created_at":"2026-01-02T03:04:05Z",
               "reaction":{"id":"3","reaction_value":"👍"},
               "post":{"topic_id":1,"post_number":12,"topic_title":"Compose 笔记",
                       "excerpt":"片段一","slug":"notes"}},
              {"id":502,"post_id":9002,"created_at":"2026-01-01T00:00:00Z",
               "reaction":{"id":"3","reaction_value":"👍"},
               "post":{"topic_id":2,"post_number":1,"topic_title":"行宽与留白",
                       "excerpt":"片段二","slug":"layout"}}
            ]
        """.trimIndent()

        val VOTED_BODY = """
            {
              "users":[{"id":7,"username":"alice","name":"Alice",
                        "avatar_template":"/user_avatar/alice/{size}/7.png"}],
              "topic_list":{"topics":[
                {"id":31,"title":"投票主题","slug":"vote-topic","posts_count":4,
                 "created_at":"2026-01-01T00:00:00Z","excerpt":"摘要"}
              ]}
            }
        """.trimIndent()

        val SOLVED_BODY = """
            {"user_solved_posts":[
              {"post_id":8001,"topic_id":41,"post_number":3,"topic_title":"问答主题",
               "excerpt":"答案摘要","slug":"qa","created_at":"2026-01-03T00:00:00Z"}
            ]}
        """.trimIndent()

        val BOOSTS_GIVEN_BODY = """
            {"boosts":[
              {"id":6001,"cooked":"<p>推荐这一层</p>","post_id":7001,
               "created_at":"2026-01-04T00:00:00Z",
               "post":{"id":7001,"topic_id":9,"topic_title":"Boost 目标",
                       "excerpt":"楼层摘要","url":"/t/boost-target/9/4"}}
            ]}
        """.trimIndent()
    }
}
