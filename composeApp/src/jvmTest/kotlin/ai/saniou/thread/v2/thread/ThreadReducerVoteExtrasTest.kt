package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewHeader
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
        topicVote: ThreadTopicVoteV2? = null,
        post: ThreadPostV2? = post(),
    ) = ThreadStateV2(
        header = previewHeader(capabilities).copy(topicVote = topicVote),
        dialect = threadDialectV2(capabilities),
        posts = listOfNotNull(post),
        phase = ThreadPhaseV2.Ready,
        isQa = true,
    )

    private fun post(
        voting: PostVoting? = PostVoting(voteCount = 7, voteDirection = null, canVote = true),
    ) = ThreadPostV2(
        id = "p2",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 2,
        authorName = "bob",
        voting = voting,
    )

    // --- topic vote -----------------------------------------------------------------------

    @Test
    fun theTopicVoteIsOptimisticAndCarriesThePreviousValue() {
        val before = ThreadTopicVoteV2(voteCount = 5, canVote = true, voted = false)
        val reduction = ThreadReducerV2.reduce(
            state(capabilities = topicVoteCaps, topicVote = before, post = null),
            ThreadEventV2.VoteTopic,
        )

        assertEquals(6L, reduction.state.header?.topicVote?.voteCount)
        assertEquals(true, reduction.state.header?.topicVote?.voted)
        val effect = reduction.effects.single() as ThreadEffectV2.SetTopicVote
        assertEquals(true, effect.voted)
        assertEquals(before, effect.previous)
    }

    @Test
    fun pressingVotedWithdrawsAndTheSettledStateIsTheServersOwnCount() {
        val before = ThreadTopicVoteV2(voteCount = 6, canVote = true, voted = true)
        val voted = ThreadReducerV2.reduce(
            state(capabilities = topicVoteCaps, topicVote = before, post = null),
            ThreadEventV2.VoteTopic,
        )
        assertEquals(5L, voted.state.header?.topicVote?.voteCount)
        assertEquals(false, voted.state.header?.topicVote?.voted)

        val server = ThreadTopicVoteV2(voteCount = 4, canVote = true, voted = false)
        val settled = ThreadReducerV2.reduce(
            voted.state,
            ThreadEventV2.TopicVoteSettled(server),
        )
        assertEquals(server, settled.state.header?.topicVote)
    }

    @Test
    fun aFailedTopicVoteRestoresTheExactPreviousStateAndKeepsTheServersText() {
        val before = ThreadTopicVoteV2(voteCount = 5, canVote = true, voted = false)
        val voted = ThreadReducerV2.reduce(
            state(capabilities = topicVoteCaps, topicVote = before, post = null),
            ThreadEventV2.VoteTopic,
        )
        val failed = ThreadReducerV2.reduce(
            voted.state,
            ThreadEventV2.TopicVoteFailed(previous = before, message = "你的投票已达上限"),
        )

        assertEquals(before, failed.state.header?.topicVote)
        assertEquals(
            "你的投票已达上限",
            failed.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message,
        )
    }

    @Test
    fun noTopicVoteEffectWithoutThePayloadPermission() {
        val readOnly = ThreadTopicVoteV2(voteCount = 5, canVote = false, voted = false)
        val byPayload = ThreadReducerV2.reduce(
            state(capabilities = topicVoteCaps, topicVote = readOnly, post = null),
            ThreadEventV2.VoteTopic,
        )
        assertTrue(byPayload.effects.isEmpty())

        val bySource = ThreadReducerV2.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities.copy(supportsTopicVote = false),
                topicVote = ThreadTopicVoteV2(5, canVote = true),
                post = null,
            ),
            ThreadEventV2.VoteTopic,
        )
        assertTrue(bySource.effects.isEmpty())
    }

    @Test
    fun theTopicVoterPanelLoadsFromTheWhoEndpoint() {
        val opened = ThreadReducerV2.reduce(
            state(
                capabilities = topicVoteCaps,
                topicVote = ThreadTopicVoteV2(3, canVote = true),
                post = null,
            ),
            ThreadEventV2.OpenTopicVoters,
        )
        assertTrue(opened.state.topicVoters.open)
        assertTrue(opened.state.topicVoters.loading)
        assertEquals(3L, opened.state.topicVoters.total)
        val effect = opened.effects.single() as ThreadEffectV2.LoadTopicVoters
        assertEquals("1001", effect.topicId)

        val loaded = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.TopicVotersLoaded(
                voters = listOf(ThreadVotedUserV2(1, "alice")),
                total = 3,
            ),
        )
        assertEquals(1, loaded.state.topicVoters.voters.size)
        assertEquals(false, loaded.state.topicVoters.loading)
    }

    @Test
    fun aZeroCountTopicDoesNotOfferAnEmptyVoterList() {
        val reduction = ThreadReducerV2.reduce(
            state(
                capabilities = topicVoteCaps,
                topicVote = ThreadTopicVoteV2(0, canVote = true),
                post = null,
            ),
            ThreadEventV2.OpenTopicVoters,
        )
        assertTrue(reduction.effects.isEmpty())
        assertEquals(false, reduction.state.topicVoters.open)
    }

    // --- Q&A voters -----------------------------------------------------------------------

    @Test
    fun theQaVoterPanelKeepsThePluginsTotal() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.OpenQaVoters("p2"))
        assertEquals("p2", opened.state.qaVoters.targetPostId)
        assertEquals(7L, opened.state.qaVoters.total)
        assertEquals(
            "p2",
            (opened.effects.single() as ThreadEffectV2.LoadQaVoters).postId,
        )

        val loaded = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.QaVotersLoaded(
                postId = "p2",
                voters = listOf(ThreadQaVoterV2(1, "alice", direction = "down")),
                total = 37,
            ),
        )
        assertEquals(37L, loaded.state.qaVoters.total)
        assertEquals("down", loaded.state.qaVoters.voters.single().direction)
    }

    // --- Q&A comments ---------------------------------------------------------------------

    @Test
    fun openingCommentsLoadsTheFirstPageAndReopeningUsesTheCache() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleQaComments("p2"))
        assertEquals("p2", opened.state.qaComments.targetPostId)
        val effect = opened.effects.single() as ThreadEffectV2.LoadQaComments
        assertEquals(0, effect.lastCommentId)
        assertEquals(false, effect.append)

        val loaded = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.QaCommentsLoaded(
                postId = "p2",
                comments = listOf(comment(11), comment(12)),
                hasMore = true,
            ),
        )
        assertEquals(2, loaded.state.qaComments.commentsOf("p2").comments.size)
        assertEquals(12L, loaded.state.qaComments.commentsOf("p2").nextCursor)

        val closed = ThreadReducerV2.reduce(loaded.state, ThreadEventV2.ToggleQaComments("p2"))
        assertNull(closed.state.qaComments.targetPostId)
        val reopened = ThreadReducerV2.reduce(closed.state, ThreadEventV2.ToggleQaComments("p2"))
        // The already loaded page is reused; no second request for the same rows.
        assertTrue(reopened.effects.isEmpty())
    }

    @Test
    fun anEmptyBatchIsTheOnlyEndTheEndpointReports() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleQaComments("p2"))
        val loaded = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.QaCommentsLoaded("p2", listOf(comment(11)), hasMore = true),
        )
        val more = ThreadReducerV2.reduce(loaded.state, ThreadEventV2.LoadMoreQaComments("p2"))
        val effect = more.effects.single() as ThreadEffectV2.LoadQaComments
        assertEquals(11L, effect.lastCommentId)
        assertEquals(true, effect.append)

        val ended = ThreadReducerV2.reduce(
            more.state,
            ThreadEventV2.QaCommentsLoaded("p2", emptyList(), append = true, hasMore = false),
        )
        assertNull(ended.state.qaComments.commentsOf("p2").nextCursor)
        assertEquals(1, ended.state.qaComments.commentsOf("p2").comments.size)
    }

    @Test
    fun aFailedFirstPageCanBeRetriedFromZero() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleQaComments("p2"))
        val failed = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.QaCommentsFailed("p2", "网络错误"),
        )
        assertEquals("网络错误", failed.state.qaComments.commentsOf("p2").error)

        val retry = ThreadReducerV2.reduce(failed.state, ThreadEventV2.LoadMoreQaComments("p2"))
        val effect = retry.effects.single() as ThreadEffectV2.LoadQaComments
        assertEquals(0L, effect.lastCommentId)
        assertEquals(false, effect.append)
    }

    @Test
    fun theDraftIsPerAnswerAndSendingCreatesOneComment() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleQaComments("p2"))
        val drafted = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.QaCommentDraftChanged("第一条评论"),
        )
        assertEquals("第一条评论", drafted.state.qaComments.draftOf("p2"))

        val sending = ThreadReducerV2.reduce(drafted.state, ThreadEventV2.SubmitQaComment("p2"))
        assertTrue(sending.state.qaComments.isSending("p2"))
        val effect = sending.effects.single() as ThreadEffectV2.CreateQaComment
        assertEquals("第一条评论", effect.raw)

        val created = ThreadReducerV2.reduce(
            sending.state,
            ThreadEventV2.QaCommentCreated("p2", comment(13)),
        )
        assertEquals(1, created.state.qaComments.commentsOf("p2").comments.size)
        assertEquals("", created.state.qaComments.draftOf("p2"))
        assertEquals(false, created.state.qaComments.isSending("p2"))
    }

    @Test
    fun aCommentLikeIsOptimisticAndAFailureFlipsItBack() {
        val opened = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleQaComments("p2"))
        val loaded = ThreadReducerV2.reduce(
            opened.state,
            ThreadEventV2.QaCommentsLoaded("p2", listOf(comment(11)), hasMore = false),
        )
        val liked = ThreadReducerV2.reduce(
            loaded.state,
            ThreadEventV2.VoteQaComment("p2", 11, vote = true),
        )
        val row = liked.state.qaComments.commentsOf("p2").comments.single()
        assertEquals(4L, row.voteCount)
        assertTrue(row.userVoted)
        val effect = liked.effects.single() as ThreadEffectV2.VoteQaComment
        assertEquals(11, effect.commentId)
        assertTrue(effect.vote)

        // The ack carries no count, so the optimistic row is the final one; a failure flips
        // exactly one toggle back.
        val failed = ThreadReducerV2.reduce(
            liked.state,
            ThreadEventV2.QaCommentVoteFailed("p2", 11, "点赞失败"),
        )
        val reverted = failed.state.qaComments.commentsOf("p2").comments.single()
        assertEquals(3L, reverted.voteCount)
        assertEquals(false, reverted.userVoted)
    }

    private fun comment(id: Long) = ThreadQaCommentV2(
        id = id,
        username = "alice",
        body = "评论 $id",
        voteCount = 3,
    )
}
