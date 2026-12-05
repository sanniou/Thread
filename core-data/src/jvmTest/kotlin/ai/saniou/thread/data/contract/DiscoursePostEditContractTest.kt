package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscoursePostActionConnector
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The reader's 编辑 action goes through [DiscoursePostActionConnector.editPost].
 *
 * Before this test the data layer had no edit call at all (`grep -rn "updatePost\|PUT(\"posts"`
 * over `core-data` returned nothing), so the 编辑 entry the page renders for
 * `supportsPostEditing` sources could only ever be a dead end.
 *
 * What is pinned here:
 *
 * - the route is `PUT /posts/<id>.json` (Discourse `posts_controller#update`);
 * - the body is form-encoded with the nested key `post[raw]` — a bare `raw` field is not what
 *   Rails `params.require(:post)` reads, so a regression to `@Field("raw")` would silently
 *   no-op on a live site while every local test still passed;
 * - `post[edit_reason]` travels as its own nested field;
 * - a server rejection becomes a failed `Result` carrying the server's message, never a
 *   silent success.
 */
class DiscoursePostEditContractTest {

    @Test
    fun editingAPostPutsTheRawBodyAsNestedPostFields() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/posts/102.json",
                status = 200,
                body = """{"post":{"id":102,"raw":"edited body","cooked":"<p>edited body</p>",
                    "updated_at":"2026-07-16T10:00:00.000Z","version":2}}""",
            ),
        ).use { contract ->
            val actions = DiscoursePostActionConnector(context(contract))

            actions.editPost("102", "edited body").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/posts/102.json", request.path)
            assertTrue(
                request.bodyContentType?.startsWith("application/x-www-form-urlencoded") == true,
                "edit body must be form-encoded, was ${request.bodyContentType}",
            )
            assertEquals(mapOf("post[raw]" to "edited body"), request.formFields())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun anEditReasonTravelsAsPostEditReason() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/posts/102.json",
                status = 200,
                body = """{"post":{"id":102,"raw":"fixed typo"}}""",
            ),
        ).use { contract ->
            // The connector's public signature carries only the body, so the optional
            // `edit_reason` field is asserted on the API surface the connector calls.
            contract.ktorfit.createDiscourseApi().updatePost(
                id = "102",
                raw = "fixed typo",
                editReason = "fixed typo",
            )

            assertEquals(
                mapOf("post[raw]" to "fixed typo", "post[edit_reason]" to "fixed typo"),
                contract.harness.requests.single().formFields(),
            )
        }
    }

    @Test
    fun aServerRejectionIsAFailureAndNotASilentSuccess() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/posts/102.json",
                status = 403,
                body = """{"errors":["您不能编辑该帖子的作者"]}""",
            ),
        ).use { contract ->
            val actions = DiscoursePostActionConnector(context(contract))

            val result = actions.editPost("102", "nope")

            assertTrue(result.isFailure, "a 403 must not be reported as a saved edit")
            assertFalse(result.isSuccess)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(
                message.contains("403") || message.contains("不能编辑"),
                "the server's message must reach the caller, was: $message",
            )
        }
    }

    @Test
    fun aValidationErrorOnTheBodyIsAFailure() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/posts/102.json",
                status = 422,
                body = """{"errors":["正文过短"]}""",
            ),
        ).use { contract ->
            val actions = DiscoursePostActionConnector(context(contract))

            val result = actions.editPost("102", "")

            assertTrue(result.isFailure)
            assertEquals("/posts/102.json", contract.harness.requests.single().path)
        }
    }

    private fun context(contract: KtorfitContract): DiscourseConnectorContext =
        DiscourseConnectorContext(
            api = contract.ktorfit.createDiscourseApi(),
            sourceId = SOURCE_ID,
            sourceName = SOURCE_NAME,
            baseUrl = "https://fixture.thread.test",
        )

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
