package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseAssignConnector
import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscoursePolicyConnector
import ai.saniou.thread.data.source.discourse.DiscourseUserProfileConnector
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Request-shape contracts for the three safety endpoints the v2 surfaces call.
 *
 * Each route was read from the plugin/controller source, not guessed: a wrong path or a bare
 * (non-nested) parameter would 404/400 on a live site while every local state test still passed,
 * so the shape is what is pinned here.
 *
 * - user report: `POST /u/{username}/profile-flags` with `flag_type_id` (+ `message`,
 *   `confirmed` only where the server reads them) — `user_profile_flags#create`;
 * - assignment: `PUT /assign/claim/{topic_id}` and `PUT /assign/unassign` with
 *   `target_type=Topic` — `discourse-assign`;
 * - policy: `PUT /policy/accept` / `PUT /policy/unaccept` with `post_id` — `discourse-policy`.
 */
class DiscourseSafetyContractTest {

    @Test
    fun reportingAProfilePostsTheFlagIdAsAFormField() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/u/alice/profile-flags",
                status = 201,
                body = """{"profile_flag":{"id":31}}""",
            ),
        ).use { contract ->
            val connector = userProfileConnector(contract)

            connector.reportProfile(username = "alice", flagTypeId = 7).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/u/alice/profile-flags", request.path)
            assertTrue(
                request.bodyContentType?.startsWith("application/x-www-form-urlencoded") == true,
                "the flag body must be form-encoded, was ${request.bodyContentType}",
            )
            assertEquals(mapOf("flag_type_id" to "7"), request.formFields())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aRequiredMessageAndTheIllegalConfirmationTravelOnlyWhenGiven() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/u/alice/profile-flags",
                status = 201,
                body = """{"profile_flag":{"id":32}}""",
            ),
        ).use { contract ->
            userProfileConnector(contract).reportProfile(
                username = "alice",
                flagTypeId = 9,
                message = "  冒充官方  ",
                confirmed = true,
            ).getOrThrow()

            assertEquals(
                mapOf(
                    "flag_type_id" to "9",
                    "message" to "冒充官方",
                    "confirmed" to "true",
                ),
                contract.harness.requests.single().formFields(),
            )
        }
    }

    @Test
    fun aRejectedProfileFlagIsAFailureCarryingTheServerMessage() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/u/alice/profile-flags",
                status = 404,
                body = """{"errors":["找不到用户"]}""",
            ),
        ).use { contract ->
            val result = userProfileConnector(contract)
                .reportProfile(username = "alice", flagTypeId = 7)

            assertTrue(result.isFailure, "a 404 must not look like a submitted report")
            assertEquals("/u/alice/profile-flags", contract.harness.requests.single().path)
        }
    }

    @Test
    fun claimingATopicPutsOnlyTheTopicIdInThePath() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/assign/claim/42",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            assignConnector(contract).claimTopic("42").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/assign/claim/42", request.path)
            assertEquals(emptyMap(), request.formFields())
        }
    }

    @Test
    fun unassigningATopicSendsTheNestedTargetPair() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/assign/unassign",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            assignConnector(contract).unassignTopic("42").getOrThrow()

            assertEquals(
                mapOf("target_type" to "Topic", "target_id" to "42"),
                contract.harness.requests.single().formFields(),
            )
        }
    }

    @Test
    fun aMissingAssignPluginBecomesAnActionableFailure() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/assign/assign",
                status = 404,
                body = "{}",
            ),
        ).use { contract ->
            val result = assignConnector(contract).assignTopic("42", "bob")

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(
                message.contains("未启用指派"),
                "a 404 means the plugin is absent and must be reported as such, was: $message",
            )
        }
    }

    @Test
    fun acceptingAPolicySendsThePostIdAndNothingElse() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/policy/accept",
                status = 200,
                body = """{"success":"OK"}""",
            ),
            FixtureExchange(
                HttpMethod.Put,
                "/policy/unaccept",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        ).use { contract ->
            val policy = policyConnector(contract)

            policy.accept("777").getOrThrow()
            policy.revoke("777").getOrThrow()

            val requests = contract.harness.requests
            assertEquals(listOf("/policy/accept", "/policy/unaccept"), requests.map { it.path })
            requests.forEach { request ->
                assertEquals("PUT", request.method)
                assertEquals(mapOf("post_id" to "777"), request.formFields())
            }
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aMissingPolicyPluginBecomesAnActionableFailure() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(HttpMethod.Put, "/policy/accept", status = 404, body = "{}"),
        ).use { contract ->
            val result = policyConnector(contract).accept("777")

            assertTrue(result.isFailure)
            assertTrue(
                result.exceptionOrNull()?.message.orEmpty().contains("未启用约定"),
                "a 404 must say the plugin is absent, not silently succeed",
            )
        }
    }

    private fun context(contract: KtorfitContract): DiscourseConnectorContext =
        DiscourseConnectorContext(
            api = contract.ktorfit.createDiscourseApi(),
            sourceId = SOURCE_ID,
            sourceName = SOURCE_NAME,
            baseUrl = "https://fixture.thread.test",
        )

    private fun userProfileConnector(contract: KtorfitContract): DiscourseUserProfileConnector =
        DiscourseUserProfileConnector(context(contract))

    private fun assignConnector(contract: KtorfitContract): DiscourseAssignConnector =
        DiscourseAssignConnector(context(contract))

    private fun policyConnector(contract: KtorfitContract): DiscoursePolicyConnector =
        DiscoursePolicyConnector(context(contract))

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
