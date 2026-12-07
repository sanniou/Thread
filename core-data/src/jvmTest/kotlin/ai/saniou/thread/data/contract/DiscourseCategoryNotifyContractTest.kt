package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseCategoryNotifyConnector
import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `forum.notifyLevel` wire contract for Discourse: the current level is read from the category
 * payload, and the write is the reference client's `POST /category/{id}/notifications` with the
 * form field `notification_level`.
 */
class DiscourseCategoryNotifyContractTest {

    @Test
    fun readUsesTheCategoryPayloadsNotificationLevel() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/categories.json",
                status = 200,
                body = CATEGORIES_JSON,
            ),
        ).use { contract ->
            val connector = DiscourseCategoryNotifyConnector(context(contract))

            val level = connector.read("12").getOrThrow()

            assertEquals(2, level.currentId)
            assertEquals(
                listOf(1, 2, 3, 4, 0),
                level.options.map { it.id },
            )
            assertEquals("追踪", level.options.single { it.id == 2 }.label)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun readReportsNoCurrentLevelWhenTheCategoryIsAbsent() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/categories.json",
                status = 200,
                body = CATEGORIES_JSON,
            ),
        ).use { contract ->
            val connector = DiscourseCategoryNotifyConnector(context(contract))

            val level = connector.read("99").getOrThrow()

            assertNull(level.currentId)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun setPostsTheLevelToTheCategoryNotificationRoute() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/category/12/notifications",
                status = 200,
                body = "",
            ),
        ).use { contract ->
            val connector = DiscourseCategoryNotifyConnector(context(contract))

            connector.set("12", 3).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("POST", request.method)
            assertEquals("notification_level=3", request.bodyText)
            contract.harness.assertExhausted()
        }
    }

    private fun context(contract: KtorfitContract) = DiscourseConnectorContext(
        api = contract.ktorfit.createDiscourseApi(),
        sourceId = "discourse",
        sourceName = "Discourse",
        baseUrl = CONTRACT_BASE_URL.trimEnd('/'),
    )

    private companion object {
        val CATEGORIES_JSON = """
            {"category_list":{"can_create_category":false,"can_create_topic":true,
            "categories":[{"id":12,"name":"Kotlin","color":"0088CC","text_color":"FFFFFF",
            "slug":"kotlin","topic_count":3,"post_count":9,"description":"d",
            "description_text":"d","read_restricted":false,"notification_level":2}]}}
        """.trimIndent()
    }
}
