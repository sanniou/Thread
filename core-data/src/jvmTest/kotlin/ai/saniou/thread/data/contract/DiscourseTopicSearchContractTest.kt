package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscourseTopicSearchConnector
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * In-topic search goes through the site-wide `/search.json` route with a `topic:` filter.
 *
 * What is pinned here:
 *
 * - the query is composed the way the reference client composes it
 *   (CFluxDo `lib/providers/topic_search_provider.dart:114-119`): `<term> topic:<id>`;
 * - `type_filter=topic` travels, because Discourse only pages post results with a type filter
 *   (CFluxDo `lib/services/discourse/_search.dart:7-9`);
 * - the page parameter is one-based, as the existing `search` paging profile declares;
 * - hits expose the floor number and the blurb, never the full cooked body.
 */
class DiscourseTopicSearchContractTest {

    @Test
    fun theQueryIsTheTermPlusATopicFilterAndThePageIsOneBased() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/search.json",
                200,
                body = SEARCH_BODY,
            ),
        ).use { contract ->
            val connector = connector(contract)

            val page = connector.searchInTopic(
                topicId = "42",
                term = "  kotlin  ",
                request = PageRequest(limit = 30, queryFingerprint = "search"),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/search.json", request.path)
            val query = request.queryParameters()
            assertEquals(listOf("kotlin topic:42"), query["q"], "term first, then the topic filter")
            assertEquals(listOf("topic"), query["type_filter"])
            assertEquals(listOf("1"), query["page"], "Discourse search pages are one-based")

            assertEquals(2, page.items.size)
            val first = page.items.first()
            assertEquals(7L, first.postNumber)
            assertEquals("900", first.postId)
            assertEquals("…kotlin…", first.blurb)
            assertEquals("alice", first.username)
            assertTrue(first.blurb.isNotBlank())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aNextPageAsksForPageTwoAndKeepsTheSameQuery() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(HttpMethod.Get, "/search.json", 200, body = MORE_SEARCH_BODY),
            FixtureExchange(HttpMethod.Get, "/search.json", 200, body = SHORT_SEARCH_BODY),
        ).use { contract ->
            val connector = connector(contract)

            val first = connector.searchInTopic(
                topicId = "42",
                term = "kotlin",
                request = PageRequest(limit = 30, queryFingerprint = "search"),
            ).getOrThrow()
            val next = checkNotNull(first.next) { "more_posts=true must produce a next token" }

            val second = connector.searchInTopic(
                topicId = "42",
                term = "kotlin",
                request = PageRequest(anchor = PageAnchor.After(next), limit = 30, queryFingerprint = "search"),
            ).getOrThrow()

            val requests = contract.harness.requests.map { it.queryParameters() }
            assertEquals(listOf("1"), requests[0]["page"])
            assertEquals(listOf("2"), requests[1]["page"], "the token must continue on page 2")
            assertEquals(listOf("kotlin topic:42"), requests[1]["q"])
            assertNull(second.next, "a short page without more_posts has no next")
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aBlankTermIsRejectedWithoutCallingTheServer() = runBlocking {
        discourseKtorfitContract().use { contract ->
            val result = connector(contract).searchInTopic(
                topicId = "42",
                term = "   ",
                request = PageRequest(limit = 30, queryFingerprint = "search"),
            )

            assertTrue(result.isFailure)
            assertTrue(contract.harness.requests.isEmpty(), "a blank term must not reach the server")
        }
    }

    @Test
    fun aServerErrorIsAFailureCarryingTheServersText() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/search.json",
                422,
                body = """{"errors":["搜索词过短"]}""",
            ),
        ).use { contract ->
            val result = connector(contract).searchInTopic(
                topicId = "42",
                term = "k",
                request = PageRequest(limit = 30, queryFingerprint = "search"),
            )

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(message.contains("422"), message)
            assertTrue(message.contains("搜索词过短"), message)
        }
    }

    private fun connector(contract: KtorfitContract): DiscourseTopicSearchConnector =
        DiscourseTopicSearchConnector(
            DiscourseConnectorContext(
                api = contract.ktorfit.createDiscourseApi(),
                sourceId = SOURCE_ID,
                sourceName = SOURCE_NAME,
                baseUrl = "https://fixture.thread.test",
            ),
        )

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"

        const val SEARCH_BODY = """
            {"posts":[
               {"id":900,"username":"alice","blurb":"…kotlin…","post_number":7,
                "created_at":"2026-01-02T03:04:05.000Z","topic_id":42,
                "cooked":"<p>full body</p>"},
               {"id":901,"username":"bob","blurb":"…also kotlin…","post_number":9,
                "created_at":"2026-01-03T03:04:05.000Z","topic_id":42,
                "cooked":"<p>other body</p>"}
             ],
             "topics":[],"posts_count":2,"more_posts":false}
        """

        val MORE_SEARCH_BODY: String = buildString {
            append("""{"posts":[""")
            repeat(30) { index ->
                if (index > 0) append(',')
                append(
                    """{"id":${1000 + index},"username":"u$index","blurb":"hit $index",""" +
                        """"post_number":${index + 1},"created_at":"2026-01-04T03:04:05.000Z",""" +
                        """"topic_id":42}""",
                )
            }
            append("""],"posts_count":31,"more_posts":true}""")
        }

        const val SHORT_SEARCH_BODY = """
            {"posts":[{"id":2000,"username":"last","blurb":"last hit","post_number":77,
                       "created_at":"2026-01-05T03:04:05.000Z","topic_id":42}],"posts_count":1,"more_posts":false}
        """
    }
}
