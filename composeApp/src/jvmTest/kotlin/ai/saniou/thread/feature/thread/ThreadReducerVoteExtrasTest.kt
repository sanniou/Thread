package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Family 1.7 vote extras: topic upvote, Q&A voters and Q&A comments.
 *
 * The reducer asserts the server's own values: the topic vote settles to `vote_count`, the Q&A
 * voter panel keeps `total_voters_count`, and a comments page only claims more when the last
 * request was non-empty (the endpoint reports no total).
 */
class ThreadReducerVoteExtrasTest {

    private val topicVoteCaps: SourceCapabilities =
        PreviewDiscourseCapabilities.copy(supportsTopicVote = true)

    private val qaCaps: SourceCapabilities = PreviewDiscourseCapabilities.copy(
        supportsPostVoting = true,
        supportsTopicVote = true,
    )

    private fun state(
        capabilities: SourceCapabilities = qaCaps,
        topicVote: ThreadTopicVote? = null,
        post: ThreadPost? = post(),
    ) = ThreadState(
        header = previewHeader(capabilities).copy(topicVote = topicVote),
        dialect = threadDialect(capabilities),
        posts = listOfNotNull(post),
        phase = ThreadPhase.Ready,
        isQa = true,
    )

    private fun post(
        voting: PostVoting? = PostVoting(voteCount = 7, voteDirection = null, canVote = true),
    ) = ThreadPost(
        id = "p2",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 2,
        authorName = "bob",
        voting = voting,
    )

    // --- topic vote -----------------------------------------------------------------------

    @Test
    fun theTopicVoteIsOptimisticAndCarriesThePreviousValue() {
        val before = ThreadTopicVote(voteCount = 5, canVote = true, voted = false)
        val reduction = ThreadReducer.reduce(
            state(capabilities = topicVoteCaps, topicVote = before, post = null),
            ThreadEvent.VoteTopic,
        )

        assertEquals(6L, reduction.state.header?.topicVote?.voteCount)
        assertEquals(true, reduction.state.header?.topicVote?.voted)
        val effect = reduction.effects.single() as ThreadEffect.SetTopicVote
        assertEquals(true, effect.voted)
        assertEquals(before, effect.previous)
    }

    @Test
    fun pressingVotedWithdrawsAndTheSettledStateIsTheServersOwnCount() {
        val before = ThreadTopicVote(voteCount = 6, canVote = true, voted = true)
        val voted = ThreadReducer.reduce(
            state(capabilities = topicVoteCaps, topicVote = before, post = null),
            ThreadEvent.VoteTopic,
        )
        assertEquals(5L, voted.state.header?.topicVote?.voteCount)
        assertEquals(false, voted.state.header?.topicVote?.voted)

        val server = ThreadTopicVote(voteCount = 4, canVote = true, voted = false)
        val settled = ThreadReducer.reduce(
            voted.state,
            ThreadEvent.TopicVoteSettled(server),
        )
        assertEquals(server, settled.state.header?.topicVote)
    }

    @Test
    fun aFailedTopicVoteRestoresTheExactPreviousStateAndKeepsTheServersText() {
        val before = ThreadTopicVote(voteCount = 5, canVote = true, voted = false)
        val voted = ThreadReducer.reduce(
            state(capabilities = topicVoteCaps, topicVote = before, post = null),
            ThreadEvent.VoteTopic,
        )
        val failed = ThreadReducer.reduce(
            voted.state,
            ThreadEvent.TopicVoteFailed(previous = before, message = "你的投票已达上限"),
        )

        assertEquals(before, failed.state.header?.topicVote)
        assertEquals(
            "你的投票已达上限",
            failed.effects.filterIsInstance<ThreadEffect.Notify>().single().message,
        )
    }

    @Test
    fun noTopicVoteEffectWithoutThePayloadPermission() {
        val readOnly = ThreadTopicVote(voteCount = 5, canVote = false, voted = false)
        val byPayload = ThreadReducer.reduce(
            state(capabilities = topicVoteCaps, topicVote = readOnly, post = null),
            ThreadEvent.VoteTopic,
        )
        assertTrue(byPayload.effects.isEmpty())

        val bySource = ThreadReducer.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities.copy(supportsTopicVote = false),
                topicVote = ThreadTopicVote(5, canVote = true),
                post = null,
            ),
            ThreadEvent.VoteTopic,
        )
        assertTrue(bySource.effects.isEmpty())
    }

    @Test
    fun theTopicVoterPanelLoadsFromTheWhoEndpoint() {
        val opened = ThreadReducer.reduce(
            state(
                capabilities = topicVoteCaps,
                topicVote = ThreadTopicVote(3, canVote = true),
                post = null,
            ),
            ThreadEvent.OpenTopicVoters,
        )
        assertTrue(opened.state.topicVoters.open)
        assertTrue(opened.state.topicVoters.loading)
        assertEquals(3L, opened.state.topicVoters.total)
        val effect = opened.effects.single() as ThreadEffect.LoadTopicVoters
        assertEquals("1001", effect.topicId)

        val loaded = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.TopicVotersLoaded(
                voters = listOf(ThreadVotedUser(1, "alice")),
                total = 3,
            ),
        )
        assertEquals(1, loaded.state.topicVoters.voters.size)
        assertEquals(false, loaded.state.topicVoters.loading)
    }

    @Test
    fun aZeroCountTopicDoesNotOfferAnEmptyVoterList() {
        val reduction = ThreadReducer.reduce(
            state(
                capabilities = topicVoteCaps,
                topicVote = ThreadTopicVote(0, canVote = true),
                post = null,
            ),
            ThreadEvent.OpenTopicVoters,
        )
        assertTrue(reduction.effects.isEmpty())
        assertEquals(false, reduction.state.topicVoters.open)
    }

    // --- Q&A voters -----------------------------------------------------------------------

    @Test
    fun theQaVoterPanelKeepsThePluginsTotal() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.OpenQaVoters("p2"))
        assertEquals("p2", opened.state.qaVoters.targetPostId)
        assertEquals(7L, opened.state.qaVoters.total)
        assertEquals(
            "p2",
            (opened.effects.single() as ThreadEffect.LoadQaVoters).postId,
        )

        val loaded = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.QaVotersLoaded(
                postId = "p2",
                voters = listOf(ThreadQaVoter(1, "alice", direction = "down")),
                total = 37,
            ),
        )
        assertEquals(37L, loaded.state.qaVoters.total)
        assertEquals("down", loaded.state.qaVoters.voters.single().direction)
    }

    // --- Q&A comments ---------------------------------------------------------------------

    @Test
    fun openingCommentsLoadsTheFirstPageAndReopeningUsesTheCache() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.ToggleQaComments("p2"))
        assertEquals("p2", opened.state.qaComments.targetPostId)
        val effect = opened.effects.single() as ThreadEffect.LoadQaComments
        assertEquals(0, effect.lastCommentId)
        assertEquals(false, effect.append)

        val loaded = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.QaCommentsLoaded(
                postId = "p2",
                comments = listOf(comment(11), comment(12)),
                hasMore = true,
            ),
        )
        assertEquals(2, loaded.state.qaComments.commentsOf("p2").comments.size)
        assertEquals(12L, loaded.state.qaComments.commentsOf("p2").nextCursor)

        val closed = ThreadReducer.reduce(loaded.state, ThreadEvent.ToggleQaComments("p2"))
        assertNull(closed.state.qaComments.targetPostId)
        val reopened = ThreadReducer.reduce(closed.state, ThreadEvent.ToggleQaComments("p2"))
        // The already loaded page is reused; no second request for the same rows.
        assertTrue(reopened.effects.isEmpty())
    }

    @Test
    fun anEmptyBatchIsTheOnlyEndTheEndpointReports() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.ToggleQaComments("p2"))
        val loaded = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.QaCommentsLoaded("p2", listOf(comment(11)), hasMore = true),
        )
        val more = ThreadReducer.reduce(loaded.state, ThreadEvent.LoadMoreQaComments("p2"))
        val effect = more.effects.single() as ThreadEffect.LoadQaComments
        assertEquals(11L, effect.lastCommentId)
        assertEquals(true, effect.append)

        val ended = ThreadReducer.reduce(
            more.state,
            ThreadEvent.QaCommentsLoaded("p2", emptyList(), append = true, hasMore = false),
        )
        assertNull(ended.state.qaComments.commentsOf("p2").nextCursor)
        assertEquals(1, ended.state.qaComments.commentsOf("p2").comments.size)
    }

    @Test
    fun aFailedFirstPageCanBeRetriedFromZero() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.ToggleQaComments("p2"))
        val failed = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.QaCommentsFailed("p2", "网络错误"),
        )
        assertEquals("网络错误", failed.state.qaComments.commentsOf("p2").error)

        val retry = ThreadReducer.reduce(failed.state, ThreadEvent.LoadMoreQaComments("p2"))
        val effect = retry.effects.single() as ThreadEffect.LoadQaComments
        assertEquals(0L, effect.lastCommentId)
        assertEquals(false, effect.append)
    }

    @Test
    fun theDraftIsPerAnswerAndSendingCreatesOneComment() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.ToggleQaComments("p2"))
        val drafted = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.QaCommentDraftChanged("第一条评论"),
        )
        assertEquals("第一条评论", drafted.state.qaComments.draftOf("p2"))

        val sending = ThreadReducer.reduce(drafted.state, ThreadEvent.SubmitQaComment("p2"))
        assertTrue(sending.state.qaComments.isSending("p2"))
        val effect = sending.effects.single() as ThreadEffect.CreateQaComment
        assertEquals("第一条评论", effect.raw)

        val created = ThreadReducer.reduce(
            sending.state,
            ThreadEvent.QaCommentCreated("p2", comment(13)),
        )
        assertEquals(1, created.state.qaComments.commentsOf("p2").comments.size)
        assertEquals("", created.state.qaComments.draftOf("p2"))
        assertEquals(false, created.state.qaComments.isSending("p2"))
    }

    @Test
    fun aCommentLikeIsOptimisticAndAFailureFlipsItBack() {
        val opened = ThreadReducer.reduce(state(), ThreadEvent.ToggleQaComments("p2"))
        val loaded = ThreadReducer.reduce(
            opened.state,
            ThreadEvent.QaCommentsLoaded("p2", listOf(comment(11)), hasMore = false),
        )
        val liked = ThreadReducer.reduce(
            loaded.state,
            ThreadEvent.VoteQaComment("p2", 11, vote = true),
        )
        val row = liked.state.qaComments.commentsOf("p2").comments.single()
        assertEquals(4L, row.voteCount)
        assertTrue(row.userVoted)
        val effect = liked.effects.single() as ThreadEffect.VoteQaComment
        assertEquals(11, effect.commentId)
        assertTrue(effect.vote)

        // The ack carries no count, so the optimistic row is the final one; a failure flips
        // exactly one toggle back.
        val failed = ThreadReducer.reduce(
            liked.state,
            ThreadEvent.QaCommentVoteFailed("p2", 11, "点赞失败"),
        )
        val reverted = failed.state.qaComments.commentsOf("p2").comments.single()
        assertEquals(3L, reverted.voteCount)
        assertEquals(false, reverted.userVoted)
    }

    private fun comment(id: Long) = ThreadQaComment(
        id = id,
        username = "alice",
        body = "评论 $id",
        voteCount = 3,
    )
}
