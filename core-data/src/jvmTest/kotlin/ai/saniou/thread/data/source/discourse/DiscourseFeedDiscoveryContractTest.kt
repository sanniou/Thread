package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Wire contract for the feed axes the discovery surface now sends.
 *
 * The existing `DiscourseCapabilityContractTest` covers the filter paths, the category paths and
 * the tag/`match_all_tags` encoding. This file pins the three combinations the new controls
 * produce: the `new` subset's second value, a `top` read with a period, and a tag read that keeps
 * a non-latest filter — the combination the tag picker creates when 排行 is active.
 */
class DiscourseFeedDiscoveryContractTest {

    @Test
    fun newSubsetTopPeriodAndTagFilterKeepTheirOwnQueryAxes() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Get, "/new.json", 200, "discourse/latest-success.json"),
            FixtureExchange(HttpMethod.Get, "/top.json", 200, "discourse/latest-success.json"),
            FixtureExchange(
                HttpMethod.Get,
                "/tag/kotlin/l/top.json",
                200,
                "discourse/latest-success.json",
            ),
        ).use { contract ->
            val connector = contract.feedConnector()

            connector.getFeedPage(
                FeedRequest(filter = FeedFilter.NEW, subset = "replies"),
            ).getOrThrow()
            connector.getFeedPage(
                FeedRequest(filter = FeedFilter.TOP, period = "yearly"),
            ).getOrThrow()
            connector.getFeedPage(
                FeedRequest(
                    filter = FeedFilter.TOP,
                    tags = listOf("kotlin", "compose"),
                    matchAllTags = true,
                    period = "all",
                ),
            ).getOrThrow()

            val requests = contract.harness.requests
            assertEquals(
                mapOf("subset" to listOf("replies")),
                requests[0].queryParameters(),
                "the replies subset is a query value, not a different path",
            )
            assertEquals(
                mapOf("period" to listOf("yearly")),
                requests[1].queryParameters(),
            )
            assertEquals(
                mapOf(
                    "tags[]" to listOf("compose"),
                    "match_all_tags" to listOf("true"),
                    "period" to listOf("all"),
                ),
                requests[2].queryParameters(),
                "the first tag lives in the path, the rest stay query parameters",
            )
            contract.harness.assertExhausted()
        }
    }

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.feedConnector(): DiscourseFeedConnector =
        DiscourseFeedConnector(
            DiscourseConnectorContext(
                api = api,
                sourceId = SOURCE_ID,
                sourceName = SOURCE_NAME,
                baseUrl = "https://fixture.thread.test",
            ) { emptyMap() },
        )

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
