package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PostVoting

/**
 * Answer order of a Q&A topic (`discourse-post-voting`).
 *
 * [Votes] is the server's default order for `question_answer` topics; [Latest] is the same topic
 * read with `filter=activity`, the plugin's own chronological switch. There is no third option
 * because the plugin has none.
 */
enum class ThreadOrderV2(val label: String) {
    Votes("票数"),
    Latest("最新"),
}

/** Vote directions, in the plugin's own `1` / `-1` encoding (`PostVoting.voteDirection`). */
internal const val VOTE_UP = 1
internal const val VOTE_DOWN = -1

/**
 * Q&A post voting (`discourse-post-voting`): 赞成/反对 on one answer.
 *
 * The optimistic arithmetic is the plugin's own
 * (`post-voting-vote-controls.gjs`): a first vote moves the count by ±1, a flip moves it by
 * ±2, and withdrawing the current direction moves it back by one. The failure event carries
 * the exact [PostVoting] instance the post had before the tap, so a rollback restores that
 * value instead of re-deriving it — the two paths cannot drift apart.
 *
 * Nothing here invents a count: a post whose payload reported no `post_voting_vote_count`
 * never reaches this reducer, because the mapper left `voting` null.
 */
internal object ThreadVoteReducerV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.VotePost -> onVote(state, event)
        is ThreadEventV2.PostVoteSettled -> onSettled(state, event)
        is ThreadEventV2.PostVoteFailed -> onFailed(state, event)
        ThreadEventV2.VoteTopic -> onVoteTopic(state)
        is ThreadEventV2.TopicVoteSettled -> onTopicSettled(state, event)
        is ThreadEventV2.TopicVoteFailed -> onTopicFailed(state, event)
        ThreadEventV2.OpenTopicVoters -> onOpenTopicVoters(state)
        ThreadEventV2.DismissTopicVoters ->
            state.copy(topicVoters = state.topicVoters.copy(open = false)).reduction()
        is ThreadEventV2.TopicVotersLoaded -> onTopicVotersLoaded(state, event)
        is ThreadEventV2.TopicVotersFailed -> onTopicVotersFailed(state, event)
        is ThreadEventV2.OpenQaVoters -> onOpenQaVoters(state, event.postId)
        ThreadEventV2.DismissQaVoters ->
            state.copy(qaVoters = state.qaVoters.copy(open = false)).reduction()
        is ThreadEventV2.QaVotersLoaded -> onQaVotersLoaded(state, event)
        is ThreadEventV2.QaVotersFailed -> onQaVotersFailed(state, event)
        else -> state.reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // Topic upvote (`discourse-topic-voting`)
    // ---------------------------------------------------------------------------------------------

    /**
     * One topic vote, optimistic only in the direction the server will echo back.
     *
     * The plugin's response carries `vote_count`, so the optimistic value is replaced by the
     * server's own aggregate on settle; [TopicVoteFailed] restores the exact prior value.
     */
    private fun onVoteTopic(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsTopicVote) return state.reduction()
        val header = state.header ?: return state.reduction()
        val vote = header.topicVote ?: return state.reduction()
        if (!vote.canVote) return state.reduction()
        val target = !vote.voted
        val optimistic = vote.copy(
            voted = target,
            voteCount = (vote.voteCount + if (target) 1 else -1).coerceAtLeast(0),
        )
        return state.copy(header = header.copy(topicVote = optimistic)).reduction(
            ThreadEffectV2.SetTopicVote(header.topicId, target, previous = vote),
        )
    }

    private fun onTopicSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.TopicVoteSettled,
    ): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        return state.copy(header = header.copy(topicVote = event.vote)).reduction()
    }

    private fun onTopicFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.TopicVoteFailed,
    ): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        return state.copy(header = header.copy(topicVote = event.previous)).reduction(
            // The plugin's text names the real reason (vote limit reached, closed topic), which
            // a generic failure string would throw away.
            ThreadEffectV2.Notify(event.message ?: "话题投票失败，已还原"),
        )
    }

    private fun onOpenTopicVoters(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsTopicVote) return state.reduction()
        val header = state.header ?: return state.reduction()
        val vote = header.topicVote ?: return state.reduction()
        if (vote.voteCount <= 0) return state.reduction()
        return state.copy(
            topicVoters = state.topicVoters.copy(
                open = true,
                loading = true,
                voters = emptyList(),
                total = vote.voteCount,
                error = null,
            ),
        ).reduction(ThreadEffectV2.LoadTopicVoters(header.topicId))
    }

    private fun onTopicVotersLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.TopicVotersLoaded,
    ): ThreadReductionV2 = state.copy(
        topicVoters = state.topicVoters.copy(
            open = true,
            loading = false,
            voters = event.voters,
            total = event.total,
            error = null,
        ),
    ).reduction()

    private fun onTopicVotersFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.TopicVotersFailed,
    ): ThreadReductionV2 = state.copy(
        topicVoters = state.topicVoters.copy(
            loading = false,
            error = event.message ?: "投票人加载失败",
        ),
    ).reduction()

    private fun onOpenQaVoters(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsPostVoting) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val voting = post.voting ?: return state.reduction()
        if (voting.voteCount <= 0) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        return state.copy(
            qaVoters = ThreadQaVotersStateV2(
                targetPostId = postId,
                open = true,
                loading = true,
                total = voting.voteCount,
            ),
        ).reduction(ThreadEffectV2.LoadQaVoters(topicId, post.id))
    }

    private fun onQaVotersLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.QaVotersLoaded,
    ): ThreadReductionV2 {
        if (state.qaVoters.targetPostId != event.postId) return state.reduction()
        return state.copy(
            qaVoters = state.qaVoters.copy(
                open = true,
                loading = false,
                voters = event.voters,
                total = event.total,
                error = null,
            ),
        ).reduction()
    }

    private fun onQaVotersFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.QaVotersFailed,
    ): ThreadReductionV2 {
        if (state.qaVoters.targetPostId != event.postId) return state.reduction()
        return state.copy(
            qaVoters = state.qaVoters.copy(
                loading = false,
                error = event.message ?: "投票人加载失败",
            ),
        ).reduction()
    }

    private fun onVote(state: ThreadStateV2, event: ThreadEventV2.VotePost): ThreadReductionV2 {
        if (!state.dialect.supportsPostVoting) return state.reduction()
        val post = state.post(event.postId) ?: return state.reduction()
        val voting = post.voting ?: return state.reduction()
        // No control is rendered without the permission, and a stale tap must not slip through
        // the same gate: an affordance the payload did not grant would 403 on a live site.
        if (!voting.canVote) return state.reduction()
        if (event.direction != VOTE_UP && event.direction != VOTE_DOWN) return state.reduction()

        // Pressing the active direction withdraws it; pressing the other one flips the vote.
        val target = if (voting.voteDirection == event.direction) null else event.direction
        val optimistic = PostVoting(
            voteCount = settleCount(voting.voteDirection, target, voting.voteCount),
            voteDirection = target,
            canVote = voting.canVote,
        )
        val next = state.copy(posts = state.posts.replaced(post.copy(voting = optimistic)))
        return next.reduction(
            ThreadEffectV2.SetPostVote(
                topicId = post.topicId,
                postId = post.id,
                direction = target,
                previous = voting,
            ),
        )
    }

    private fun onSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.PostVoteSettled,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(posts = state.posts.replaced(post.copy(voting = event.voting))).reduction()
    }

    private fun onFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.PostVoteFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val restored = state.copy(posts = state.posts.replaced(post.copy(voting = event.previous)))
        // The server's text verbatim: it names the real reason (vote window closed, own post,
        // archived topic), which a generic "投票失败" would throw away.
        return restored.reduction(ThreadEffectV2.Notify(event.message ?: "投票失败，已还原"))
    }

    /**
     * The count after moving from [from] to [to].
     *
     * Mirrors the plugin: no previous vote → ±1, opposite direction → ±2, withdrawing → ∓1.
     * A count can never go negative even if the server's aggregate was stale.
     */
    private fun settleCount(from: Int?, to: Int?, count: Long): Long {
        val delta: Int = when {
            from == null && to == null -> 0
            from == null -> to ?: 0
            to == null -> -from
            else -> to * 2
        }
        return (count + delta).coerceAtLeast(0)
    }
}
