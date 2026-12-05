package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscourseNestedThreadConnector
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The nested (tree) view is served by three optional Discourse plugin routes. What is pinned
 * here is exactly what a regression would silently break:
 *
 * - the routes and their query parameters (`sort`, zero-based `page`, `depth`, `track_visit`),
 *   taken from CFluxDo `lib/services/discourse/_nested.dart:8-66`;
 * - a full page yields a next token, a short page yields none;
 * - a 404 is the site saying "no nested view plugin", never an empty tree.
 */
class DiscourseNestedContractTest {

    @Test
    fun rootsRequestSendsSortZeroBasedPageAndTrackVisit() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/n/topic/42.json",
                status = 200,
                body = ROOTS_BODY,
            ),
        ).use { contract ->
            val connector = connector(contract)

            val page = connector.getNestedRoots(
                topicId = "42",
                sort = "old",
                request = PageRequest(limit = 20, queryFingerprint = "nested"),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/n/topic/42.json", request.path)
            val query = request.queryParameters()
            assertEquals(listOf("old"), query["sort"], "sort must be the reader's sort order")
            assertEquals(listOf("0"), query["page"], "page is zero-based on this route")
            assertEquals(listOf("true"), query["track_visit"], "the initial load records the visit")

            assertEquals(listOf("11", "12"), page.items.map { it.postNumber.toString() })
            assertEquals("101", page.items.first().postId)
            assertEquals("alice", page.items.first().authorName)
            assertNull(page.items.first().childCount, "a payload without a count must not report 0")
            assertNull(page.next, "has_more_roots=false must not produce a next token")
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aFullRootsPageWithMoreRootsProducesTheNextToken() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(HttpMethod.Get, "/n/topic/42.json", 200, body = FULL_ROOTS_BODY),
            FixtureExchange(HttpMethod.Get, "/n/topic/42.json", 200, body = SHORT_ROOTS_BODY),
        ).use { contract ->
            val connector = connector(contract)

            val first = connector.getNestedRoots(
                topicId = "42",
                sort = "old",
                request = PageRequest(limit = 20, queryFingerprint = "nested"),
            ).getOrThrow()

            assertEquals(20, first.items.size)
            assertTrue(first.hasMore)
            val next = checkNotNull(first.next) { "has_more_roots=true must produce a next token" }

            val second = connector.getNestedRoots(
                topicId = "42",
                sort = "old",
                request = PageRequest(anchor = PageAnchor.After(next), limit = 20, queryFingerprint = "nested"),
            ).getOrThrow()

            val pages = contract.harness.requests.map { it.queryParameters()["page"] }
            assertEquals(listOf(listOf("0"), listOf("1")), pages, "the next token must ask for page 1")
            assertEquals(1, second.items.size)
            assertNull(second.next, "a short page with has_more_roots=false has no next")
            // Paging never re-records the visit: only the initial load carries track_visit.
            assertNull(
                contract.harness.requests[1].queryParameters()["track_visit"],
                "a continuation page must not re-record the visit",
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun childrenRequestSendsDepthAndZeroBasedPage() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/n/topic/42/children/11.json",
                200,
                body = CHILDREN_BODY,
            ),
        ).use { contract ->
            val connector = connector(contract)

            val page = connector.getNestedChildren(
                topicId = "42",
                postNumber = 11,
                sort = "old",
                depth = 1,
                request = PageRequest(limit = 20, queryFingerprint = "nested"),
            ).getOrThrow()

            val query = contract.harness.requests.single().queryParameters()
            assertEquals(listOf("old"), query["sort"])
            assertEquals(listOf("0"), query["page"], "children page is zero-based too")
            assertEquals(listOf("1"), query["depth"], "depth is always sent")
            assertEquals(1, page.items.size)
            assertEquals(11L, page.items.single().parentPostNumber)
            assertEquals(1, page.items.single().depth, "depth=1 children are direct children")
            assertEquals(3, page.items.single().childCount, "a reported count is carried through")
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun childrenWithMoreProducesANextTokenAndShortPageDoesNot() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(HttpMethod.Get, "/n/topic/42/children/11.json", 200, body = FULL_CHILDREN_BODY),
            FixtureExchange(HttpMethod.Get, "/n/topic/42/children/11.json", 200, body = SHORT_CHILDREN_BODY),
        ).use { contract ->
            val connector = connector(contract)

            val first = connector.getNestedChildren(
                topicId = "42",
                postNumber = 11,
                sort = "old",
                depth = 1,
                request = PageRequest(limit = 20, queryFingerprint = "nested"),
            ).getOrThrow()
            val next = checkNotNull(first.next)

            val second = connector.getNestedChildren(
                topicId = "42",
                postNumber = 11,
                sort = "old",
                depth = 1,
                request = PageRequest(anchor = PageAnchor.After(next), limit = 20, queryFingerprint = "nested"),
            ).getOrThrow()

            assertNull(second.next)
            assertTrue(second.items.isNotEmpty())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun contextRequestSendsSortAndTrackVisitWithoutAPage() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/n/topic/42/context/11.json",
                200,
                body = CONTEXT_BODY,
            ),
        ).use { contract ->
            val connector = connector(contract)

            val context = connector.getNestedContext(topicId = "42", postNumber = 11, sort = "old")
                .getOrThrow()

            val request = contract.harness.requests.single()
            val query = request.queryParameters()
            assertEquals(listOf("old"), query["sort"])
            assertEquals(listOf("true"), query["track_visit"])
            assertNull(query["page"], "the context route has no page parameter")
            assertEquals(11L, context.target.postNumber)
            assertEquals("target", context.target.authorName)
            assertEquals(
                5L,
                context.target.parentPostNumber,
                "the ancestor chain supplies the parent floor",
            )
            assertEquals(
                listOf(2L, 5L),
                context.ancestors.map { it.postNumber },
                "ancestors arrive root-first",
            )
            assertEquals(listOf(1, 2), context.ancestors.map { it.depth })
            assertFalse(context.ancestorsTruncated)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aTruncatedAncestorChainIsReportedRatherThanFaked() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/n/topic/42/context/11.json",
                200,
                body = """
                    {"ancestors_truncated":true,
                     "ancestor_chain":[{"id":100,"username":"op","post_number":2,
                                        "cooked":"<p>op</p>"}],
                     "target_post":{"id":110,"username":"target","post_number":11,
                                    "reply_to_post_number":2,"cooked":"<p>t</p>"}}
                """,
            ),
        ).use { contract ->
            val context = connector(contract)
                .getNestedContext(topicId = "42", postNumber = 11, sort = "old")
                .getOrThrow()

            assertTrue(
                context.ancestorsTruncated,
                "the server said the chain is incomplete; the reader must be able to say so",
            )
            assertEquals(1, context.ancestors.size)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun a404MeansTheSiteHasNoNestedView() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/n/topic/42.json",
                404,
                body = """{"errors":["Not Found"]}""",
            ),
        ).use { contract ->
            val connector = connector(contract)

            val result = connector.getNestedRoots(
                topicId = "42",
                sort = "old",
                request = PageRequest(limit = 20, queryFingerprint = "nested"),
            )

            assertTrue(result.isFailure, "a 404 must not become an empty tree")
            assertEquals("该站点未启用嵌套视图", result.exceptionOrNull()?.message)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun otherErrorsKeepTheServersOwnMessage() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/n/topic/42.json",
                403,
                body = """{"errors":["您没有权限查看该话题"]}""",
            ),
        ).use { contract ->
            val result = connector(contract).getNestedRoots(
                topicId = "42",
                sort = "old",
                request = PageRequest(limit = 20, queryFingerprint = "nested"),
            )

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(message.contains("403"), message)
            assertTrue(message.contains("您没有权限查看该话题"), message)
        }
    }

    private fun connector(contract: KtorfitContract): DiscourseNestedThreadConnector =
        DiscourseNestedThreadConnector(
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

        const val ROOTS_BODY = """
            {"sort":"old","page":0,"has_more_roots":false,"roots":[
              {"id":101,"username":"alice","post_number":11,"cooked":"<p>a</p>",
               "created_at":"2026-01-02T03:04:05.000Z"},
              {"id":102,"username":"bob","post_number":12,"cooked":"<p>b</p>"}
            ]}
        """

        val FULL_ROOTS_BODY: String = buildString {
            append("""{"sort":"old","page":0,"has_more_roots":true,"roots":[""")
            repeat(20) { index ->
                if (index > 0) append(',')
                append(
                    """{"id":${200 + index},"username":"u$index","post_number":${20 + index},""" +
                        """"cooked":"<p>r$index</p>"}""",
                )
            }
            append("]}")
        }

        const val SHORT_ROOTS_BODY = """
            {"sort":"old","page":1,"has_more_roots":false,"roots":[
              {"id":999,"username":"last","post_number":99,"cooked":"<p>last</p>"}
            ]}
        """

        const val CHILDREN_BODY = """
            {"page":0,"has_more":false,"children":[
              {"id":201,"username":"carol","post_number":13,"reply_to_post_number":11,
               "cooked":"<p>c</p>","direct_reply_count":3}
            ]}
        """

        val FULL_CHILDREN_BODY: String = buildString {
            append("""{"page":0,"has_more":true,"children":[""")
            repeat(20) { index ->
                if (index > 0) append(',')
                append(
                    """{"id":${300 + index},"username":"c$index","post_number":${30 + index},""" +
                        """"reply_to_post_number":11,"cooked":"<p>c$index</p>"}""",
                )
            }
            append("]}")
        }

        const val SHORT_CHILDREN_BODY = """
            {"page":1,"has_more":false,"children":[
              {"id":401,"username":"dan","post_number":50,"reply_to_post_number":11,
               "cooked":"<p>d</p>"}
            ]}
        """

        const val CONTEXT_BODY = """
            {"ancestors_truncated":false,
             "ancestor_chain":[{"id":100,"username":"op","post_number":2,"cooked":"<p>op</p>"},
                               {"id":105,"username":"mid","post_number":5,"cooked":"<p>mid</p>",
                                "reply_to_post_number":2}],
             "target_post":{"id":110,"username":"target","post_number":11,
                            "reply_to_post_number":5,"cooked":"<p>t</p>"}}
        """
    }
}
