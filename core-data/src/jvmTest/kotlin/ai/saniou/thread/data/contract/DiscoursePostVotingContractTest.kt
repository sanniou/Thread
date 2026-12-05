package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscoursePostVotingConnector
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `discourse-post-voting` contract coverage.
 *
 * Every shape below is verified against the plugin source
 * (`plugins/discourse-post-voting/`), not guessed:
 *
 * - `config/routes.rb`: `POST /post_voting/vote` → `votes#create`,
 *   `DELETE /post_voting/vote` → `votes#destroy`.
 * - `app/controllers/post_voting/votes_controller.rb`: `params.require(:post_id)` and
 *   `vote_params[:direction]`, success is `success_json` (`{"success":"OK"}`) and a refused
 *   undo is `render_json_error(..., status: 403)`.
 * - `app/models/post_voting_vote.rb`: `direction` is `up` or `down`.
 * - `extensions/post_serializer_extension.rb`: the re-read post carries
 *   `post_voting_vote_count` (= `qa_vote_count`) and, only with a topic view,
 *   `post_voting_user_voted_direction`.
 *
 * The response bodies are hand-written to that shape: no live site is reachable here, so what
 * is pinned is the request (path, method, form fields) and the mapping of a payload that
 * matches the serializer.
 */
class DiscoursePostVotingContractTest {

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.voting(): DiscoursePostVotingConnector =
        DiscoursePostVotingConnector(context())

    /**
     * The context carries the harness's own client, because withdrawing a vote is a
     * `DELETE` with a form body that Ktorfit cannot declare and the connector therefore issues
     * on the shared `HttpClient`.
     */
    private fun KtorfitContract.context(): DiscourseConnectorContext = DiscourseConnectorContext(
        api = api,
        sourceId = "forum",
        sourceName = "Forum",
        baseUrl = CONTRACT_BASE_URL,
        httpClient = ktorfit.httpClient,
    )

    private val postWithVotes = """
        {"id":102,"post_number":2,"topic_id":9,"username":"alice",
         "reply_to_post_number":null,"yours":false,
         "post_voting_vote_count":7,"post_voting_user_voted_direction":"up",
         "post_voting_has_votes":true}
    """.trimIndent()

    @Test
    fun votingPostsTheIdAndDirectionAsFormFieldsThenReadsTheRealCount() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/post_voting/vote",
                status = 200,
                body = """{"success":"OK"}""",
            ),
            FixtureExchange(HttpMethod.Get, "/posts/102.json", status = 200, body = postWithVotes),
        )
        contract.use {
            val result = contract.voting().vote("102", "up")

            val vote = result.getOrThrow()
            assertEquals(7, vote.voteCount)
            assertEquals(1, vote.voteDirection)
            assertEquals(true, vote.canVote)

            val requests = contract.harness.requests
            assertEquals(2, requests.size, "one vote + one re-read")
            val mutation = requests[0]
            assertEquals("POST", mutation.method)
            assertEquals("/post_voting/vote", mutation.path)
            // Rails reads `params[:post_id]` / `params[:direction]`; a JSON body would 400.
            assertEquals(
                mapOf("post_id" to "102", "direction" to "up"),
                mutation.formFields(),
            )
            assertEquals("GET", requests[1].method)
            assertEquals("/posts/102.json", requests[1].path)
        }
    }

    @Test
    fun withdrawingAVoteDeletesWithAFormBodyThenReadsTheRealCount() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Delete,
                "/post_voting/vote",
                status = 200,
                body = """{"success":"OK"}""",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/posts/102.json",
                status = 200,
                body = """{"id":102,"post_number":2,"reply_to_post_number":null,
                    "post_voting_vote_count":6}""",
            ),
        )
        contract.use {
            val vote = contract.voting().removeVote("102").getOrThrow()

            assertEquals(6, vote.voteCount)
            // The re-read cannot report a direction (no topic view), so the removal itself is
            // the only fact: no vote from this reader.
            assertNull(vote.voteDirection)

            val mutation = contract.harness.requests.first()
            assertEquals("DELETE", mutation.method)
            assertEquals("/post_voting/vote", mutation.path)
            assertEquals(mapOf("post_id" to "102"), mutation.formFields())
        }
    }

    @Test
    fun aRefusedUndoSurfacesTheServersOwnText() = runBlocking {
        // Outside `post_voting_undo_vote_action_window` the controller answers 403 with the
        // localised `vote.error.undo_vote_action_window` message; the reader must show that
        // text, not a generic failure.
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Delete,
                "/post_voting/vote",
                status = 403,
                body = """{"errors":["您只能在 5 分钟内撤销投票"]}""",
            ),
        )
        contract.use {
            val result = contract.voting().removeVote("102")

            assertTrue(result.isFailure, "a 403 must not be reported as a withdrawn vote")
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue("403" in message, message)
            assertTrue("您只能在 5 分钟内撤销投票" in message, message)
        }
    }

    @Test
    fun aFailedVoteIsNeverReportedAsSuccess() = runBlocking {
        // `ensure_can_vote` rejects a second vote in the same direction with 422
        // (`vote.error.one_vote_per_post`); nothing is re-read, so no count is invented.
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/post_voting/vote",
                status = 422,
                body = """{"errors":["您已经对该帖子投过票了"]}""",
            ),
        )
        contract.use {
            val result = contract.voting().vote("102", "up")

            assertTrue(result.isFailure)
            assertTrue("您已经对该帖子投过票了" in result.exceptionOrNull()?.message.orEmpty())
            assertEquals(1, contract.harness.requests.size, "a rejected vote is not re-read")
        }
    }

    @Test
    fun anUnknownDirectionNeverReachesTheWire() = runBlocking {
        // `PostVotingVote` validates `direction` against `%w[up down]`; a client-side bug must
        // not become a server round trip.
        val contract = discourseKtorfitContract()
        contract.use {
            val result = contract.voting().vote("102", "sideways")

            assertTrue(result.isFailure)
            assertTrue(contract.harness.requests.isEmpty())
        }
    }
}
