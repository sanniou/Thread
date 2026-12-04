package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Contract coverage for the three Discourse plugins the reader now drives.
 *
 * Every path, parameter name and response shape below is pinned against the upstream source:
 * - `plugins/poll/config/routes.rb` (`PUT/DELETE /polls/vote`) and `PollSerializer`
 * - `discourse-reactions` engine (`PUT /discourse-reactions/posts/:post_id/custom-reactions/:reaction/toggle`)
 * - `discourse-solved` engine (`POST /solution/accept|unaccept`, param `id`)
 */
class DiscoursePluginContractTest {

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.context(): DiscourseConnectorContext = DiscourseConnectorContext(
        api = api,
        sourceId = "forum",
        sourceName = "Forum",
        baseUrl = "https://fixture.thread.test",
    )

    @Test
    fun aPollVotePostsTheDocumentedFormAndReturnsTheServerAggregate() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Put,
                path = "/polls/vote",
                status = 200,
                body = POLL_VOTE_RESPONSE,
            ),
        ).use { contract ->
            val connector = DiscoursePollVotingConnector(contract.context())
            val poll = connector.vote(
                topicId = "42",
                postId = "77",
                pollName = "reading-width",
                optionIds = listOf("5f0d2a", "9b1c3e"),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/polls/vote", request.path)
            val fields = request.formFields()
            assertEquals("77", fields["post_id"])
            assertEquals("reading-width", fields["poll_name"])
            assertEquals("5f0d2a", fields["options[]"] ?: fields["options"])
            assertTrue(
                request.bodyText.contains("5f0d2a") && request.bodyText.contains("9b1c3e"),
                request.bodyText,
            )

            assertEquals("reading-width", poll.id)
            assertEquals(101L, poll.totalVotes)
            assertEquals(listOf("5f0d2a"), poll.userVotedOptions)
            assertEquals(61L, poll.options.first { it.id == "5f0d2a" }.votes)
            assertTrue(poll.options.first { it.id == "5f0d2a" }.percent > 60f)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aPollVoteCanBeWithdrawnThroughTheSameRoute() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Delete,
                path = "/polls/vote",
                status = 200,
                body = POLL_VOTE_RESPONSE,
            ),
        ).use { contract ->
            val connector = DiscoursePollVotingConnector(contract.context())
            connector.removeVote(topicId = "42", postId = "77", pollName = "reading-width")
                .getOrThrow()

            val request = contract.harness.requests.single()
            val query = request.queryParameters()
            assertEquals(listOf("77"), query["post_id"])
            assertEquals(listOf("reading-width"), query["poll_name"])
        }
    }

    @Test
    fun aPollThatHidesResultsStillReturnsOptionsWithoutInventedVotes() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Put,
                path = "/polls/vote",
                status = 200,
                body = POLL_HIDDEN_RESULTS_RESPONSE,
            ),
        ).use { contract ->
            val poll = DiscoursePollVotingConnector(contract.context())
                .vote("42", "77", "secret", listOf("aaa"))
                .getOrThrow()

            assertEquals(0L, poll.totalVotes)
            assertTrue(poll.options.all { it.votes == 0L && it.percent == 0f })
        }
    }

    @Test
    fun aReactionToggleUsesThePluginRouteAndReadsThePostPayloadBack() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Put,
                path = "/discourse-reactions/posts/77/custom-reactions/heart/toggle.json",
                status = 200,
                body = POST_WITH_REACTIONS,
            ),
        ).use { contract ->
            val state = DiscoursePostReactionConnector(contract.context())
                .toggleReaction(topicId = "42", postId = "77", reaction = "heart")
                .getOrThrow()

            assertEquals("heart", state.currentReaction)
            assertEquals(
                listOf("heart" to 3L, "+1" to 1L),
                state.reactions.map { it.id to it.count },
            )
        }
    }

    @Test
    fun acceptingAnAnswerPostsTheSolvedRouteWithThePostId() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/solution/accept",
                status = 200,
                body = ACCEPTED_ANSWER_RESPONSE,
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/solution/unaccept",
                status = 200,
                body = "null",
            ),
        ).use { contract ->
            val connector = DiscourseSolvedConnector(contract.context())
            connector.acceptAnswer(topicId = "42", postId = "77").getOrThrow()
            connector.unacceptAnswer(topicId = "42", postId = "77").getOrThrow()

            val accept = contract.harness.requests[0].formFields()
            assertEquals("77", accept["id"])
            val unaccept = contract.harness.requests[1].formFields()
            assertEquals("77", unaccept["id"])
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aPostPayloadMapsPollsReactionsAndSolvedFlagsIntoPostExtras() {
        val comment = Json.decodeFromString<ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePost>(
            POST_WITH_POLL_AND_ANSWER,
        ).toDomainComment(
            sourceId = "forum",
            sourceName = "Forum",
            threadId = "42",
            sourceBaseUrl = "https://fixture.thread.test",
        )

        val extras = comment.extras
        assertEquals(1, extras.polls.size)
        val poll = extras.polls.single()
        assertEquals("reading-width", poll.id)
        assertEquals(listOf("5f0d2a"), poll.userVotedOptions)
        assertEquals(2, poll.options.size)
        assertEquals(listOf("heart" to 3L), extras.reactions.map { it.id to it.count })
        assertEquals("heart", extras.currentReaction)
        assertTrue(extras.acceptedAnswer)
        assertTrue(extras.canUnacceptAnswer)
    }

    @Test
    fun aPostWithoutPluginPayloadHasEmptyExtras() {
        val comment = Json.decodeFromString<ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePost>(
            """{"id":77,"username":"bob","cooked":"<p>hi</p>","post_number":2}""",
        ).toDomainComment("forum", "Forum", "42", "https://fixture.thread.test")

        assertTrue(comment.extras.isEmpty)
        assertNull(comment.extras.currentReaction)
    }

    private companion object {
        const val POLL_VOTE_RESPONSE = """
        {
          "poll": {
            "id": 3,
            "name": "reading-width",
            "type": "multiple",
            "status": "open",
            "results": "always",
            "voters": 101,
            "title": "多宽？",
            "options": [
              {"id": "5f0d2a", "html": "42em", "votes": 61},
              {"id": "9b1c3e", "html": "36em", "votes": 40}
            ]
          },
          "vote": ["5f0d2a"]
        }
        """

        const val POLL_HIDDEN_RESULTS_RESPONSE = """
        {
          "poll": {
            "id": 4,
            "name": "secret",
            "type": "regular",
            "status": "open",
            "results": "on_vote",
            "voters": 0,
            "options": [{"id": "aaa", "html": "A"}]
          },
          "vote": ["aaa"]
        }
        """

        const val POST_WITH_REACTIONS = """
        {
          "id": 77,
          "username": "bob",
          "post_number": 2,
          "cooked": "<p>hi</p>",
          "reactions": [
            {"id": "heart", "type": "emoji", "count": 3},
            {"id": "+1", "type": "emoji", "count": 1}
          ],
          "current_user_reaction": {"id": "heart", "type": "emoji", "can_undo": true}
        }
        """

        const val POST_WITH_POLL_AND_ANSWER = """
        {
          "id": 77,
          "username": "bob",
          "post_number": 2,
          "cooked": "<p>hi</p>",
          "polls": [
            {
              "id": 3,
              "name": "reading-width",
              "type": "multiple",
              "status": "open",
              "voters": 2,
              "options": [
                {"id": "5f0d2a", "html": "<p>42em</p>", "votes": 1},
                {"id": "9b1c3e", "html": "36em", "votes": 1}
              ]
            }
          ],
          "polls_votes": {"reading-width": ["5f0d2a"]},
          "reactions": [{"id": "heart", "type": "emoji", "count": 3}],
          "current_user_reaction": {"id": "heart", "can_undo": true},
          "accepted_answer": true,
          "can_accept_answer": false,
          "can_unaccept_answer": true
        }
        """

        const val ACCEPTED_ANSWER_RESPONSE = """
        [
          {"id": 77, "post_number": 2, "username": "bob"},
          {"id": 78, "post_number": 3, "username": "carol"}
        ]
        """
    }
}
