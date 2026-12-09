package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Q&A post voting (`discourse-post-voting`): the optimistic count, the server settle and the
 * exact rollback.
 *
 * The arithmetic under test is the plugin's own
 * (`post-voting-vote-controls.gjs`): first vote ±1, flip ±2, withdraw ∓1. The rollback is
 * asserted by identity — the failure event carries the exact `PostVoting` instance the post had,
 * so a rollback cannot drift from the optimistic branch.
 */
class ThreadReducerVoteTest {

    /**
     * The preview fixture is shared with other agents' work, so the capability this slice needs
     * is added here instead of in `Sample.kt`.
     */
    private val qaCapabilities = PreviewDiscourseCapabilities.copy(supportsPostVoting = true)

    private val up = PostVoting(voteCount = 5, voteDirection = 1, canVote = true)
    private val none = PostVoting(voteCount = 5, voteDirection = null, canVote = true)

    private fun post(voting: PostVoting? = none) = ThreadPost(
        id = "p2",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 2,
        authorName = "bob",
        voting = voting,
    )

    private fun state(
        capabilities: SourceCapabilities = qaCapabilities,
        post: ThreadPost = post(),
        isQa: Boolean = true,
    ) = ThreadState(
        header = previewHeader(capabilities),
        dialect = threadDialect(capabilities),
        posts = listOf(post),
        phase = ThreadPhase.Ready,
        isQa = isQa,
    )

    private fun ThreadState.voting(): PostVoting? = post("p2")?.voting

    @Test
    fun votingUpBumpsTheCountAndSendsOneEffect() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.VotePost("p2", VOTE_UP))

        assertEquals(6, reduction.state.voting()?.voteCount)
        assertEquals(1, reduction.state.voting()?.voteDirection)
        val effect = reduction.effects.single() as ThreadEffect.SetPostVote
        assertEquals("p2", effect.postId)
        assertEquals(VOTE_UP, effect.direction)
        // The effect carries the pre-tap value, which is what makes the rollback exact.
        assertEquals(none, effect.previous)
    }

    @Test
    fun flippingFromUpToDownMovesTheCountByTwo() {
        val reduction = ThreadReducer.reduce(
            state(post = post(up)),
            ThreadEvent.VotePost("p2", VOTE_DOWN),
        )

        assertEquals(3, reduction.state.voting()?.voteCount)
        assertEquals(VOTE_DOWN, reduction.state.voting()?.voteDirection)
        assertEquals(up, (reduction.effects.single() as ThreadEffect.SetPostVote).previous)
    }

    @Test
    fun pressingTheActiveDirectionWithdrawsTheVote() {
        val reduction = ThreadReducer.reduce(
            state(post = post(up)),
            ThreadEvent.VotePost("p2", VOTE_UP),
        )

        assertEquals(4, reduction.state.voting()?.voteCount)
        assertNull(reduction.state.voting()?.voteDirection)
        // A withdrawal is the same effect with a null direction; the connector maps it to the
        // plugin's DELETE.
        assertNull((reduction.effects.single() as ThreadEffect.SetPostVote).direction)
    }

    @Test
    fun theCountNeverGoesBelowZero() {
        val stale = PostVoting(voteCount = 0, voteDirection = 1, canVote = true)

        val reduction = ThreadReducer.reduce(
            state(post = post(stale)),
            ThreadEvent.VotePost("p2", VOTE_UP),
        )

        assertEquals(0, reduction.state.voting()?.voteCount)
    }

    @Test
    fun aFailureRestoresTheExactPreviousValueAndShowsTheServersText() {
        val voted = ThreadReducer.reduce(state(), ThreadEvent.VotePost("p2", VOTE_UP))
        val before = voted.state.voting()

        val failed = ThreadReducer.reduce(
            voted.state,
            ThreadEvent.PostVoteFailed(
                postId = "p2",
                previous = none,
                message = "您只能在 5 分钟内撤销投票",
            ),
        )

        assertEquals(none, failed.state.voting())
        assertEquals(before?.copy(voteCount = 6), voted.state.voting())
        val notify = failed.effects.filterIsInstance<ThreadEffect.Notify>().single()
        // The server's message verbatim: it names the real reason, which a generic string loses.
        assertEquals("您只能在 5 分钟内撤销投票", notify.message)
    }

    @Test
    fun aSettledVoteTakesTheServersAggregate() {
        val voted = ThreadReducer.reduce(state(), ThreadEvent.VotePost("p2", VOTE_UP))
        val server = PostVoting(voteCount = 12, voteDirection = 1, canVote = true)

        val settled = ThreadReducer.reduce(voted.state, ThreadEvent.PostVoteSettled("p2", server))

        assertEquals(server, settled.state.voting())
        assertTrue(settled.effects.isEmpty())
    }

    @Test
    fun noEffectWithoutTheCapability() {
        val tieba = state(capabilities = PreviewTiebaCapabilities, post = post(none))

        val reduction = ThreadReducer.reduce(tieba, ThreadEvent.VotePost("p2", VOTE_UP))

        assertTrue(reduction.effects.isEmpty())
        assertEquals(none, reduction.state.voting())
    }

    @Test
    fun noEffectWhenThePayloadDidNotGrantVoting() {
        val readOnly = PostVoting(voteCount = 3, voteDirection = null, canVote = false)

        val reduction = ThreadReducer.reduce(
            state(post = post(readOnly)),
            ThreadEvent.VotePost("p2", VOTE_UP),
        )

        assertTrue(reduction.effects.isEmpty(), "a control that is not rendered must not act")
        assertEquals(readOnly, reduction.state.voting())
    }

    @Test
    fun aPostWithoutVotingIgnoresTheEvent() {
        val reduction = ThreadReducer.reduce(
            state(post = post(null)),
            ThreadEvent.VotePost("p2", VOTE_UP),
        )

        assertTrue(reduction.effects.isEmpty())
        assertNull(reduction.state.voting())
    }

    // --- 排序 (票数 / 最新) -------------------------------------------------------------------

    @Test
    fun switchingToLatestReloadsWithTheActivityFilter() {
        val reduction = ThreadReducer.reduce(
            state(),
            ThreadEvent.SetVoteOrder(ThreadOrder.Latest),
        )

        assertEquals(ThreadOrder.Latest, reduction.state.voteOrder)
        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(VOTE_ORDER_ACTIVITY_FILTER, load.request.filter)
        // The server owns the order, so the loaded rows are dropped instead of re-sorted.
        assertTrue(reduction.state.posts.isEmpty())
    }

    @Test
    fun switchingBackToVotesSendsNoFilter() {
        val latest = ThreadReducer.reduce(state(), ThreadEvent.SetVoteOrder(ThreadOrder.Latest))

        val back = ThreadReducer.reduce(latest.state, ThreadEvent.SetVoteOrder(ThreadOrder.Votes))

        assertEquals(ThreadOrder.Votes, back.state.voteOrder)
        assertNull(back.effects.filterIsInstance<ThreadEffect.LoadPage>().single().request.filter)
    }

    @Test
    fun theOrderSwitchIsANoOpOnANonQaTopic() {
        val reduction = ThreadReducer.reduce(
            state(isQa = false),
            ThreadEvent.SetVoteOrder(ThreadOrder.Latest),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(ThreadOrder.Votes, reduction.state.voteOrder)
    }

    @Test
    fun theOrderSwitchIsANoOpWithoutTheCapability() {
        val reduction = ThreadReducer.reduce(
            state(capabilities = PreviewTiebaCapabilities),
            ThreadEvent.SetVoteOrder(ThreadOrder.Latest),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(ThreadOrder.Votes, reduction.state.voteOrder)
    }

    @Test
    fun selectingTheCurrentOrderDoesNothing() {
        val reduction = ThreadReducer.reduce(
            state(),
            ThreadEvent.SetVoteOrder(ThreadOrder.Votes),
        )

        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.posts.isEmpty())
    }
}
