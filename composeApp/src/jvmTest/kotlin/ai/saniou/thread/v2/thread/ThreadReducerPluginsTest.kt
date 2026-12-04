package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Poll voting, emoji reactions and accepted answers: the optimistic branch, the server settle
 * and the exact rollback. A source that does not advertise the feature never produces an effect.
 */
class ThreadReducerPluginsTest {

    private val poll = ThreadPollV2(
        name = "reading-width",
        question = "多宽？",
        options = listOf(
            ThreadPollOptionV2("a", "42em", 0.6f, 60),
            ThreadPollOptionV2("b", "36em", 0.4f, 40),
        ),
        totalVotes = 100,
    )

    private fun post(
        poll: ThreadPollV2? = this.poll,
        reactions: List<ThreadReactionV2> = emptyList(),
        mine: String? = null,
        canAccept: Boolean = true,
    ) = ThreadPostV2(
        id = "p2",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 2,
        authorName = "bob",
        poll = poll,
        reactions = reactions,
        myReaction = mine,
        canAcceptAnswer = canAccept,
    )

    private fun state(
        capabilities: SourceCapabilities = PreviewDiscourseCapabilities,
        post: ThreadPostV2 = post(),
        reactions: List<String> = listOf("heart", "+1", "laughing"),
    ) = ThreadStateV2(
        header = previewHeader(capabilities),
        dialect = threadDialectV2(capabilities),
        posts = listOf(post),
        phase = ThreadPhaseV2.Ready,
        availableReactions = reactions,
    )

    // --- polls -------------------------------------------------------------------------------

    @Test
    fun aSingleChoicePollKeepsExactlyOneSelection() {
        val first = ThreadReducerV2.reduce(state(), ThreadEventV2.TogglePollOption("p2", "a"))
        assertEquals(setOf("a"), first.state.pollSelection(first.state.post("p2")!!))

        val second = ThreadReducerV2.reduce(first.state, ThreadEventV2.TogglePollOption("p2", "b"))
        assertEquals(setOf("b"), second.state.pollSelection(second.state.post("p2")!!))

        val cleared = ThreadReducerV2.reduce(second.state, ThreadEventV2.TogglePollOption("p2", "b"))
        assertTrue(cleared.state.pollSelection(cleared.state.post("p2")!!).isEmpty())
        assertTrue(first.effects.isEmpty(), "selecting an option sends nothing yet")
    }

    @Test
    fun aMultiChoicePollAccumulatesAndRemoves() {
        val multi = state(post = post(poll = poll.copy(multiSelect = true)))
        val both = ThreadReducerV2.reduce(multi, ThreadEventV2.TogglePollOption("p2", "a"))
            .let { ThreadReducerV2.reduce(it.state, ThreadEventV2.TogglePollOption("p2", "b")) }
        assertEquals(setOf("a", "b"), both.state.pollSelection(both.state.post("p2")!!))

        val removed = ThreadReducerV2.reduce(both.state, ThreadEventV2.TogglePollOption("p2", "a"))
        assertEquals(setOf("b"), removed.state.pollSelection(removed.state.post("p2")!!))
    }

    @Test
    fun submittingSendsThePollNameAndSelectionThenTakesTheServerAggregate() {
        val selected = ThreadReducerV2.reduce(
            state(),
            ThreadEventV2.TogglePollOption("p2", "a"),
        ).state
        val submitting = ThreadReducerV2.reduce(selected, ThreadEventV2.SubmitPollVote("p2"))

        val effect = submitting.effects.filterIsInstance<ThreadEffectV2.VotePoll>().single()
        assertEquals("1001", effect.topicId)
        assertEquals("p2", effect.postId)
        assertEquals("reading-width", effect.pollName)
        assertEquals(listOf("a"), effect.optionIds)
        assertTrue("p2" in submitting.state.pollSubmitting)

        val serverPoll = poll.copy(
            totalVotes = 101,
            options = listOf(
                ThreadPollOptionV2("a", "42em", 0.61f, 61),
                ThreadPollOptionV2("b", "36em", 0.39f, 40),
            ),
            voted = true,
            votedOptionIds = setOf("a"),
        )
        val settled = ThreadReducerV2.reduce(
            submitting.state,
            ThreadEventV2.PollVoteSettled("p2", serverPoll),
        )
        assertEquals(101, settled.state.post("p2")!!.poll!!.totalVotes)
        assertEquals("p2" in settled.state.pollSubmitting, false)
        assertTrue(settled.state.pollSelections.isEmpty(), "the server state replaced the guess")
        assertEquals(setOf("a"), settled.state.pollSelection(settled.state.post("p2")!!))
    }

    @Test
    fun aFailedVoteRollsBackToTheServerVotes() {
        val votedPoll = poll.copy(voted = true, votedOptionIds = setOf("b"))
        val state = state(post = post(poll = votedPoll))
        val selected = ThreadReducerV2.reduce(state, ThreadEventV2.TogglePollOption("p2", "a")).state
        val submitting = ThreadReducerV2.reduce(selected, ThreadEventV2.SubmitPollVote("p2")).state

        val failed = ThreadReducerV2.reduce(
            submitting,
            ThreadEventV2.PollVoteFailed("p2", "网络错误"),
        )
        assertEquals(setOf("b"), failed.state.pollSelection(failed.state.post("p2")!!))
        assertFalse("p2" in failed.state.pollSubmitting)
        assertTrue(failed.effects.filterIsInstance<ThreadEffectV2.Notify>().isNotEmpty())
    }

    @Test
    fun aClosedPollCannotBeSelectedOrSubmitted() {
        val closed = state(post = post(poll = poll.copy(closed = true)))
        val toggled = ThreadReducerV2.reduce(closed, ThreadEventV2.TogglePollOption("p2", "a"))
        assertTrue(toggled.state.pollSelections.isEmpty())

        val submitted = ThreadReducerV2.reduce(closed, ThreadEventV2.SubmitPollVote("p2"))
        assertTrue(submitted.effects.none { it is ThreadEffectV2.VotePoll })
    }

    @Test
    fun aSourceWithoutPollVotingNeverSendsAVote() {
        val tieba = state(
            capabilities = PreviewTiebaCapabilities.copy(hasPoll = true),
            post = post(),
        )
        val submitted = ThreadReducerV2.reduce(tieba, ThreadEventV2.SubmitPollVote("p2"))
        assertTrue(submitted.effects.none { it is ThreadEffectV2.VotePoll })
    }

    // --- reactions ---------------------------------------------------------------------------

    @Test
    fun aReactionIsOptimisticAndSettledFromTheServer() {
        val start = state(post = post(reactions = listOf(ThreadReactionV2("heart", 3))))
        val tapped = ThreadReducerV2.reduce(start, ThreadEventV2.ToggleReaction("p2", "+1"))

        val effect = tapped.effects.filterIsInstance<ThreadEffectV2.SetReaction>().single()
        assertEquals("+1", effect.reaction)
        assertNull(effect.previous)
        assertEquals("+1", tapped.state.post("p2")!!.myReaction)
        assertEquals(1, tapped.state.post("p2")!!.reactions.first { it.id == "+1" }.count)

        val settled = ThreadReducerV2.reduce(
            tapped.state,
            ThreadEventV2.ReactionSettled(
                postId = "p2",
                reactions = listOf(ThreadReactionV2("heart", 3), ThreadReactionV2("+1", 9)),
                mine = "+1",
            ),
        )
        assertEquals(9, settled.state.post("p2")!!.reactions.first { it.id == "+1" }.count)
        assertEquals("+1", settled.state.post("p2")!!.myReaction)
    }

    @Test
    fun aFailedReactionRestoresThePreviousReactionExactly() {
        val start = state(
            post = post(
                reactions = listOf(ThreadReactionV2("heart", 4), ThreadReactionV2("clap", 1)),
                mine = "heart",
            ),
            reactions = listOf("heart", "clap"),
        )
        val tapped = ThreadReducerV2.reduce(start, ThreadEventV2.ToggleReaction("p2", "clap"))
        assertEquals(3, tapped.state.post("p2")!!.reactions.first { it.id == "heart" }.count)
        assertEquals(2, tapped.state.post("p2")!!.reactions.first { it.id == "clap" }.count)

        val failed = ThreadReducerV2.reduce(
            tapped.state,
            ThreadEventV2.ReactionFailed(postId = "p2", previous = "heart", message = "失败了"),
        )
        val post = failed.state.post("p2")!!
        assertEquals("heart", post.myReaction)
        assertEquals(4, post.reactions.first { it.id == "heart" }.count)
        assertEquals(1, post.reactions.first { it.id == "clap" }.count)
    }

    @Test
    fun aReactionOutsideTheSitePaletteIsNeverSent() {
        val start = state(post = post())
        val reduction = ThreadReducerV2.reduce(start, ThreadEventV2.ToggleReaction("p2", "tada"))
        assertTrue(reduction.effects.isEmpty())
        assertNull(reduction.state.post("p2")!!.myReaction)
    }

    // --- accepted answers --------------------------------------------------------------------

    @Test
    fun acceptingAnAnswerIsOptimisticAndSettles() {
        val start = state()
        val accepted = ThreadReducerV2.reduce(start, ThreadEventV2.ToggleAcceptedAnswer("p2"))
        val effect = accepted.effects.filterIsInstance<ThreadEffectV2.SetAcceptedAnswer>().single()
        assertEquals(true, effect.accepted)
        assertTrue(accepted.state.post("p2")!!.acceptedAnswer)

        val settled = ThreadReducerV2.reduce(
            accepted.state,
            ThreadEventV2.AcceptedAnswerSettled("p2", accepted = true),
        )
        assertTrue(settled.state.post("p2")!!.acceptedAnswer)
    }

    @Test
    fun aRejectedAcceptRollsBackAndANonSolvedSourceHasNoAction() {
        val accepted = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleAcceptedAnswer("p2")).state
        val failed = ThreadReducerV2.reduce(
            accepted,
            ThreadEventV2.AcceptedAnswerFailed("p2", "无权操作"),
        )
        assertFalse(failed.state.post("p2")!!.acceptedAnswer)

        // The presentation layer only sets `canAcceptAnswer` for sources that advertise the
        // solved plugin, so a Tieba commit without that flag has no action.
        val tieba = state(capabilities = PreviewTiebaCapabilities, post = post(canAccept = false))
        val ignored = ThreadReducerV2.reduce(tieba, ThreadEventV2.ToggleAcceptedAnswer("p2"))
        assertTrue(ignored.effects.isEmpty())
    }
}
