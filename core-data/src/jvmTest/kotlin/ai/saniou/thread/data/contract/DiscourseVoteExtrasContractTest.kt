package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscoursePostReactionConnector
import ai.saniou.thread.data.source.discourse.DiscoursePostVotingConnector
import ai.saniou.thread.data.source.discourse.DiscourseTopicVoteConnector
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Family 1.7 reaction/vote extras: topic voting, who-reacted, Q&A voters and Q&A comments.
 *
 * Every shape is pinned against the reference client's request/response contract
 * (`CFluxDo lib/services/discourse/_voting.dart`, `_posts.dart:419`,
 * `lib/models/topic_vote.dart`, `lib/models/topic.dart:156-205`). The fixture bodies are
 * hand-written to that shape; what is asserted is the serialized request (path, method,
 * query/form fields) and the mapping of the server's own numbers.
 */
class DiscourseVoteExtrasContractTest {

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.context(): DiscourseConnectorContext = DiscourseConnectorContext(
        api = api,
        sourceId = "forum",
        sourceName = "Forum",
        baseUrl = CONTRACT_BASE_URL,
        httpClient = ktorfit.httpClient,
    )

    private fun KtorfitContract.topicVote() = DiscourseTopicVoteConnector(context())
    private fun KtorfitContract.voting() = DiscoursePostVotingConnector(context())
    private fun KtorfitContract.reactions() = DiscoursePostReactionConnector(context())

    @Test
    fun topicVotePostsTheTopicIdAndReadsTheServerCount() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/voting/vote",
                status = 200,
                body = """{"can_vote":true,"vote_limit":5,"vote_count":42,"votes_left":4,"alert":false}""",
            ),
        )
        contract.use {
            val state = contract.topicVote().vote("9").getOrThrow()

            assertEquals(42L, state.voteCount)
            assertEquals(4L, state.votesLeft)
            assertTrue(state.canVote)
            assertTrue(state.voted)

            val request = contract.harness.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/voting/vote", request.path)
            // Rails reads `params[:topic_id]` from the form body.
            assertEquals(mapOf("topic_id" to "9"), request.formFields())
        }
    }

    @Test
    fun topicUnvoteUsesItsOwnRouteAndReportsNotVoted() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/voting/unvote",
                status = 200,
                body = """{"can_vote":true,"vote_limit":5,"vote_count":41,"votes_left":5}""",
            ),
        )
        contract.use {
            val state = contract.topicVote().unvote("9").getOrThrow()

            assertEquals(41L, state.voteCount)
            assertEquals(false, state.voted)
            val request = contract.harness.requests.single()
            assertEquals("/voting/unvote", request.path)
            assertEquals(mapOf("topic_id" to "9"), request.formFields())
        }
    }

    @Test
    fun topicVotersReadTheWhoQueryAndMapTheBareArray() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/voting/who",
                status = 200,
                body = """[
                    {"id":7,"username":"alice","name":"Alice","avatar_template":"/u/a/{size}.png"},
                    {"id":8,"username":"bob","name":null,"avatar_template":""}
                ]""",
            ),
        )
        contract.use {
            val voters = contract.topicVote().voters("9").getOrThrow()

            assertEquals(listOf("alice", "bob"), voters.map { it.username })
            assertEquals("Alice", voters[0].name)
            val request = contract.harness.requests.single()
            assertEquals("/voting/who", request.path)
            assertEquals(mapOf("topic_id" to listOf("9")), request.queryParameters())
        }
    }

    @Test
    fun qaVotersReadThePostQueryAndKeepTheServerTotal() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/post_voting/voters",
                status = 200,
                body = """{"voters":[
                    {"id":1,"username":"alice","direction":"up"},
                    {"id":2,"username":"bob","direction":"down"}
                ],"total_voters_count":37}""",
            ),
        )
        contract.use {
            val page = contract.voting().voters("102").getOrThrow()

            // The plugin caps the rows; 37 is the real total and must survive.
            assertEquals(37, page.total)
            assertEquals(listOf("up", "down"), page.voters.map { it.direction })
            val request = contract.harness.requests.single()
            assertEquals("/post_voting/voters", request.path)
            assertEquals(mapOf("post_id" to listOf("102")), request.queryParameters())
        }
    }

    @Test
    fun qaCommentsReadTheIncrementalCursorAndPostTheRawForm() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/post_voting/comments",
                status = 200,
                body = """{"comments":[
                    {"id":11,"username":"alice","raw":"第一条","cooked":"<p>第一条</p>",
                     "post_voting_vote_count":3,"user_voted":true}
                ]}""",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/post_voting/comments",
                status = 200,
                body = """{"id":12,"username":"alice","raw":"第二条",
                    "cooked":"<p>第二条</p>","post_voting_vote_count":0}""",
            ),
        )
        contract.use {
            val page = contract.voting().comments("102", 10).getOrThrow()
            assertEquals(11L, page.single().id)
            assertEquals(3L, page.single().voteCount)
            assertTrue(page.single().userVoted)

            val created = contract.voting().createComment("102", "第二条").getOrThrow()
            assertEquals(12L, created.id)

            val requests = contract.harness.requests
            assertEquals("/post_voting/comments", requests[0].path)
            assertEquals(
                mapOf("post_id" to listOf("102"), "last_comment_id" to listOf("10")),
                requests[0].queryParameters(),
            )
            assertEquals("POST", requests[1].method)
            assertEquals(
                mapOf("post_id" to "102", "raw" to "第二条"),
                requests[1].formFields(),
            )
        }
    }

    @Test
    fun qaCommentLikePostsTheCommentIdAndUnvoteUsesDelete() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/post_voting/vote/comment",
                status = 200,
                body = """{"success":"OK"}""",
            ),
            FixtureExchange(
                HttpMethod.Delete,
                "/post_voting/vote/comment",
                status = 200,
                body = """{"success":"OK"}""",
            ),
        )
        contract.use {
            contract.voting().voteComment(11, true).getOrThrow()
            contract.voting().voteComment(11, false).getOrThrow()

            val requests = contract.harness.requests
            assertEquals(mapOf("comment_id" to "11"), requests[0].formFields())
            assertEquals("DELETE", requests[1].method)
            assertEquals(mapOf("comment_id" to listOf("11")), requests[1].queryParameters())
        }
    }

    @Test
    fun reactionUsersReadThePluginRouteAndKeepGroupCounts() = runBlocking {
        val contract = discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/discourse-reactions/posts/102/reactions-users.json",
                status = 200,
                body = """{"reaction_users":[
                    {"id":"heart","count":9,
                     "users":[{"id":1,"username":"alice","name":"Alice","avatar_template":"/u/a/{size}.png"}]},
                    {"id":"+1","count":2,"users":[]}
                ]}""",
            ),
        )
        contract.use {
            val groups = contract.reactions().reactionUsers("9", "102").getOrThrow()

            assertEquals(listOf("heart", "+1"), groups.map { it.id })
            assertEquals(9L, groups[0].count)
            assertEquals("alice", groups[0].users.single().username)
            // The users array is a page: the group count is the server total, not its size.
            assertEquals(2L, groups[1].count)
            assertTrue(groups[1].users.isEmpty())

            val request = contract.harness.requests.single()
            assertEquals("/discourse-reactions/posts/102/reactions-users.json", request.path)
        }
    }
}
