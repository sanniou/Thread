package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseChatConnector
import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseChatAiApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Wire contract for `discourse-ai` channel summaries.
 *
 * The route is `POST /discourse-ai/summarization/channels/{id}?since=N` and the plugin accepts only
 * 1/3/6/12/24/72/168 hours. Two things must never regress:
 * - the request shape (path without the API prefix, `since` as a query parameter),
 * - the client-side refusal of an out-of-allowlist window *before* anything reaches the engine,
 *   so a rejected value can never cost one of the server's six runs per five minutes.
 */
class DiscourseChatAiContractTest {

    @Test
    fun summarizeChannelPostsToThePluginRouteWithSinceAsAQueryParameter() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/channels/42",
                200,
                body = """{"summary":"大家主要讨论了发布节奏与回滚预案。"}""",
            ),
        ).use { contract ->
            val connector = contract.chatConnector()
            assertTrue(connector.supportsAiSummary, "the factory wired the plugin route")

            val summary = connector.summarizeChannel("42", sinceHours = 24).getOrThrow()

            assertEquals("大家主要讨论了发布节奏与回滚预案。", summary)
            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Post.value, request.method)
            assertEquals("/discourse-ai/summarization/channels/42", request.path)
            assertEquals(mapOf("since" to listOf("24")), request.queryParameters())
            assertExhausted(contract)
        }
    }

    @Test
    fun anOutOfAllowlistWindowNeverReachesTheEngine() = runBlocking {
        // No fixture is registered: any request would fail with "Unexpected connector request".
        contract().use { contract ->
            val connector = contract.chatConnector()

            val rejected = connector.summarizeChannel("42", sinceHours = 5)

            assertTrue(rejected.isFailure)
            assertIs<IllegalArgumentException>(rejected.exceptionOrNull())
            assertTrue(
                rejected.exceptionOrNull()?.message.orEmpty().contains("5"),
                "the message names the rejected window: ${rejected.exceptionOrNull()?.message}",
            )
            assertTrue(contract.harness.requests.isEmpty(), "nothing was sent")
            assertExhausted(contract)
        }
    }

    @Test
    fun aNonNumericChannelIdIsRejectedBeforeTheRequest() = runBlocking {
        contract().use { contract ->
            val result = contract.chatConnector().summarizeChannel("general", 24)

            assertTrue(result.isFailure)
            assertIs<IllegalArgumentException>(result.exceptionOrNull())
            assertTrue(contract.harness.requests.isEmpty())
            assertExhausted(contract)
        }
    }

    @Test
    fun aSiteWithoutThePluginFailsHonestlyInsteadOfReturningAnEmptySummary() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/channels/42",
                404,
                body = """{"errors":["The requested URL was not found"]}""",
            ),
        ).use { contract ->
            val result = contract.chatConnector().summarizeChannel("42", 24)

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(message.contains("discourse-ai"), "honest plugin message, was: $message")
            assertTrue(message.contains("404"), "keeps the status for diagnostics, was: $message")
            assertExhausted(contract)
        }
    }

    @Test
    fun aForbiddenPluginIsReportedAsDisabledNotAsABrokenRequest() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/channels/42",
                403,
                body = """{"errors":["You are not permitted to view this chat channel"]}""",
            ),
        ).use { contract ->
            val message = contract.chatConnector()
                .summarizeChannel("42", 1)
                .exceptionOrNull()
                ?.message
                .orEmpty()

            assertTrue(message.contains("未启用 discourse-ai"), "was: $message")
            assertExhausted(contract)
        }
    }

    @Test
    fun anEmptySummaryBodyIsAFailureNotABlankSuccess() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/channels/42",
                200,
                body = """{"summary":""}""",
            ),
        ).use { contract ->
            val result = contract.chatConnector().summarizeChannel("42", 72)

            assertTrue(result.isFailure, "an empty summariser answer is not a summary")
            assertFalse(result.isSuccess)
            assertExhausted(contract)
        }
    }

    @Test
    fun aConnectorWithoutThePluginRouteClaimsNoCapability() = runBlocking {
        contract().use { contract ->
            val connector = DiscourseChatConnector(
                DiscourseConnectorContext(
                    api = contract.ktorfit.createDiscourseApi(),
                    sourceId = SOURCE_ID,
                    sourceName = SOURCE_NAME,
                    baseUrl = "https://fixture.thread.test",
                ),
            )

            assertFalse(connector.supportsAiSummary)
            assertTrue(connector.summarizeChannel("42", 24).isFailure)
            assertTrue(contract.harness.requests.isEmpty())
            assertExhausted(contract)
        }
    }

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private fun assertExhausted(contract: KtorfitContract) = contract.harness.assertExhausted()

    private fun KtorfitContract.chatConnector(): DiscourseChatConnector =
        DiscourseChatConnector(
            DiscourseConnectorContext(
                api = ktorfit.createDiscourseApi(),
                sourceId = SOURCE_ID,
                sourceName = SOURCE_NAME,
                baseUrl = "https://fixture.thread.test",
                chatAi = ktorfit.createDiscourseChatAiApi(),
            ),
        )

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
