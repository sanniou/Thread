package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.BodyMarkupV2

/**
 * Post-level transitions: actions (like/save/report/delete/block/edit), poll votes, emoji
 * reactions and accepted answers.
 *
 * Every optimistic branch publishes the same deterministic transformation that its failure
 * event reverses, so a failed connector call never leaves a phantom count behind. Actions that
 * the source did not advertise (no reaction palette, no poll voting, no solved flags) are no-ops
 * with no effect, never a dead button.
 */
internal object ThreadReducerPostV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.ToggleLike -> toggleLike(state, event.postId)
        is ThreadEventV2.LikeSettled -> onLikeSettled(state, event)
        is ThreadEventV2.LikeFailed -> onLikeFailed(state, event)
        is ThreadEventV2.ToggleSaved -> toggleSaved(state, event.postId)
        is ThreadEventV2.SaveFailed -> onSaveFailed(state, event)
        is ThreadEventV2.OpenMenu -> state.copy(menuPostId = event.postId).reduction()
        ThreadEventV2.DismissMenu -> state.copy(menuPostId = null).reduction()
        ThreadEventV2.ShareThread -> state.reduction(
            ThreadEffectV2.ShareThread(
                title = state.header?.title.orEmpty().ifBlank { "帖子" },
                link = state.header?.link.orEmpty(),
            ),
        )
        is ThreadEventV2.CopyPostLink -> onCopyPostLink(state, event.postId)
        is ThreadEventV2.SharePost -> onSharePost(state, event.postId)
        is ThreadEventV2.ReportPost -> onReportPost(state, event.postId)
        is ThreadEventV2.BlockAuthor -> onBlockAuthor(state, event.postId)
        is ThreadEventV2.BlockAuthorSucceeded -> onBlockAuthorSucceeded(state, event)
        is ThreadEventV2.BlockAuthorFailed -> state.copy(menuPostId = null).reduction(
            ThreadEffectV2.Notify(event.message ?: "屏蔽失败"),
        )
        is ThreadEventV2.EditPost -> onEditPost(state, event.postId)
        is ThreadEventV2.RequestDeletePost -> onRequestDelete(state, event.postId)
        is ThreadEventV2.ConfirmDeletePost -> onConfirmDelete(state, event.postId)
        ThreadEventV2.DismissDelete -> state.copy(deleteTargetPostId = null).reduction()
        is ThreadEventV2.DeleteSettled -> onDeleteSettled(state, event)
        is ThreadEventV2.RecoverPost -> onRecoverPost(state, event.postId)
        is ThreadEventV2.RecoverSettled -> onRecoverSettled(state, event)
        is ThreadEventV2.TogglePollOption -> togglePollOption(state, event)
        is ThreadEventV2.SubmitPollVote -> submitPollVote(state, event.postId)
        is ThreadEventV2.PollVoteSettled -> onPollVoteSettled(state, event)
        is ThreadEventV2.PollVoteFailed -> onPollVoteFailed(state, event)
        is ThreadEventV2.ToggleReaction -> toggleReaction(state, event)
        is ThreadEventV2.ReactionSettled -> onReactionSettled(state, event)
        is ThreadEventV2.ReactionFailed -> onReactionFailed(state, event)
        // Palette / who-reacted / 踩 (own reducer: they either read a server list or mark an
        // action the server accepted, and share no arithmetic with the toggle above).
        is ThreadEventV2.OpenReactionPalette,
        ThreadEventV2.DismissReactionPalette,
        is ThreadEventV2.OpenReactionUsers,
        ThreadEventV2.DismissReactionUsers,
        is ThreadEventV2.ReactionUsersLoaded,
        is ThreadEventV2.ReactionUsersFailed,
        is ThreadEventV2.DownvotePost,
        is ThreadEventV2.PostDownvoted,
        is ThreadEventV2.PostDownvoteFailed -> ThreadReactionReducerV2.reduce(state, event)
        // Q&A comments (`discourse-post-voting`), kept in their own reducer.
        is ThreadEventV2.ToggleQaComments,
        is ThreadEventV2.LoadMoreQaComments,
        is ThreadEventV2.QaCommentsLoaded,
        is ThreadEventV2.QaCommentsFailed,
        is ThreadEventV2.QaCommentDraftChanged,
        is ThreadEventV2.SubmitQaComment,
        is ThreadEventV2.QaCommentCreated,
        is ThreadEventV2.QaCommentCreateFailed,
        is ThreadEventV2.VoteQaComment,
        is ThreadEventV2.QaCommentVoteFailed -> ThreadVoteCommentsReducerV2.reduce(state, event)
        is ThreadEventV2.TogglePolicy -> togglePolicy(state, event.postId)
        is ThreadEventV2.PolicySettled -> onPolicySettled(state, event)
        is ThreadEventV2.PolicyFailed -> onPolicyFailed(state, event)
        is ThreadEventV2.ToggleAcceptedAnswer -> toggleAcceptedAnswer(state, event.postId)
        is ThreadEventV2.AcceptedAnswerSettled -> onAcceptedAnswerSettled(state, event)
        is ThreadEventV2.AcceptedAnswerFailed -> onAcceptedAnswerFailed(state, event)
        // Q&A post voting (`discourse-post-voting`).
        is ThreadEventV2.VotePost,
        is ThreadEventV2.PostVoteSettled,
        is ThreadEventV2.PostVoteFailed -> ThreadVoteReducerV2.reduce(state, event)
        // Boost transitions (`discourse-boosts`).
        is ThreadEventV2.OpenBoostComposer,
        ThreadEventV2.DismissBoostComposer,
        is ThreadEventV2.BoostTextChanged,
        ThreadEventV2.SubmitBoost,
        is ThreadEventV2.BoostSettled,
        is ThreadEventV2.BoostFailed,
        is ThreadEventV2.OpenBoostMenu,
        ThreadEventV2.DismissBoostMenu,
        is ThreadEventV2.RequestDeleteBoost,
        ThreadEventV2.DismissDeleteBoost,
        is ThreadEventV2.ConfirmDeleteBoost,
        is ThreadEventV2.BoostDeleted,
        is ThreadEventV2.BoostDeleteFailed,
        is ThreadEventV2.OpenBoostFlag,
        ThreadEventV2.DismissBoostFlag,
        is ThreadEventV2.BoostFlagReasonsLoaded,
        is ThreadEventV2.SubmitBoostFlag,
        is ThreadEventV2.BoostFlagSettled,
        is ThreadEventV2.BoostFlagFailed -> ThreadReducerBoostV2.reduce(state, event)
        else -> state.reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------------------------------

    private fun toggleLike(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsLike) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val liked = !post.liked
        val updated = post.copy(
            liked = liked,
            likeCount = if (liked) post.likeCount + 1 else (post.likeCount - 1).coerceAtLeast(0),
        )
        val next = state.copy(posts = state.posts.replaced(updated))
        return next.reduction(
            ThreadEffectV2.SetLike(
                topicId = updated.topicId,
                postId = updated.id,
                liked = liked,
            ),
        )
    }

    private fun onLikeSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.LikeSettled,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(post.copy(likeCount = event.count, liked = event.liked)),
        ).reduction()
    }

    private fun onLikeFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.LikeFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val previous = post.copy(
            liked = !post.liked,
            likeCount = if (post.liked) (post.likeCount - 1).coerceAtLeast(0) else post.likeCount + 1,
        )
        return state.copy(posts = state.posts.replaced(previous)).reduction(
            ThreadEffectV2.Notify(event.message ?: "点赞失败，已还原"),
        )
    }

    private fun toggleSaved(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val saved = !post.saved
        val updated = post.copy(saved = saved)
        val next = state.copy(posts = state.posts.replaced(updated))
        return next.reduction(
            ThreadEffectV2.SetSaved(postId = updated.id, saved = saved),
            ThreadEffectV2.Notify(if (saved) "已收藏" else "已取消收藏"),
        )
    }

    private fun onSaveFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.SaveFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(post.copy(saved = !post.saved)),
        ).reduction(ThreadEffectV2.Notify(event.message ?: "收藏失败，已还原"))
    }

    private fun onCopyPostLink(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val link = post.link.ifBlank { state.header?.link.orEmpty() }
        if (link.isBlank()) return state.reduction(ThreadEffectV2.Notify("无可复制的链接"))
        // No success notice here: the clipboard write is an effect, and only the store knows
        // whether it landed. Claiming 「已复制」 in the reducer made a failed copy look done.
        return state.copy(menuPostId = null).reduction(ThreadEffectV2.CopyText(link))
    }

    private fun onSharePost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val link = post.link.ifBlank { state.header?.link.orEmpty() }
        return state.copy(menuPostId = null).reduction(
            ThreadEffectV2.ShareThread(
                title = state.header?.title.orEmpty().ifBlank { "帖子" },
                link = link,
            ),
        )
    }

    private fun onReportPost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!state.dialect.supportsReport || !post.canReport) return state.reduction()
        return state.copy(menuPostId = null).reduction(ThreadEffectV2.ReportPost(post.id))
    }

    private fun onBlockAuthor(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        return state.copy(menuPostId = null).reduction(
            ThreadEffectV2.BlockAuthor(post.authorId, post.authorName),
        )
    }

    /**
     * The local rule is written. The rows it hides stay on screen until the next load
     * because the window is already in memory; the banner says so instead of letting the
     * reader wonder why nothing changed.
     */
    private fun onBlockAuthorSucceeded(
        state: ThreadStateV2,
        event: ThreadEventV2.BlockAuthorSucceeded,
    ): ThreadReductionV2 {
        val name = event.authorName.ifBlank { event.authorId }
        return state.reduction(
            ThreadEffectV2.Notify("已屏蔽 $name，重新加载后生效"),
        )
    }

    /**
     * 编辑 enters edit mode for one post: the dock prefills that post's text and its send
     * button becomes 保存. The menu closes in the same transition, and an already-open reply
     * draft is replaced because the composer has one buffer.
     *
     * The prefill is the post's *plain* text (`BodyMarkupV2.toPlainText`): the reader row
     * holds the rendered body (Discourse `cooked` HTML, Tieba markup), and the connector
     * wants composer syntax. Plain text is the honest common denominator — a rich body
     * loses its inline formatting rather than being re-sent as escaped HTML.
     */
    private fun onEditPost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canEdit) return state.reduction()
        return state.copy(
            menuPostId = null,
            composer = state.composer.copy(
                expanded = true,
                text = BodyMarkupV2.toPlainText(post.body),
                replyToPostId = null,
                replyToName = null,
                quotePostId = null,
                quoteLabel = null,
                attachments = emptyList(),
                emojiOpen = false,
                error = null,
                draftStatus = DraftStatusV2.Idle,
                editingPostId = post.id,
            ),
        ).reduction()
    }

    private fun onRequestDelete(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canDelete) return state.reduction()
        return state.copy(menuPostId = null, deleteTargetPostId = post.id).reduction()
    }

    private fun onConfirmDelete(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (state.deleteTargetPostId != postId) return state.reduction()
        return state.copy(deleteTargetPostId = null).reduction(ThreadEffectV2.DeletePost(postId))
    }

    private fun onDeleteSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.DeleteSettled,
    ): ThreadReductionV2 {
        if (event.message != null) {
            return state.reduction(ThreadEffectV2.Notify(event.message))
        }
        return state.copy(posts = state.posts.filterNot { it.id == event.postId }).reduction(
            ThreadEffectV2.Notify("已删除"),
        )
    }

    /**
     * 恢复 is only offered for a floor the server flagged deleted *and* recoverable, so an
     * event that arrives for any other row is a no-op rather than a request the server would
     * refuse.
     */
    private fun onRecoverPost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.isDeleted || !post.canRecover) return state.reduction()
        if (postId in state.recoveringPostIds) return state.reduction()
        return state.copy(
            menuPostId = null,
            recoveringPostIds = state.recoveringPostIds + postId,
        ).reduction(ThreadEffectV2.RecoverPost(postId))
    }

    /**
     * The floor stays deleted on failure: the server's message is the only thing that changed,
     * and repainting the body would claim a restore that did not happen.
     */
    private fun onRecoverSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.RecoverSettled,
    ): ThreadReductionV2 {
        val next = state.copy(recoveringPostIds = state.recoveringPostIds - event.postId)
        if (event.message != null) return next.reduction(ThreadEffectV2.Notify(event.message))
        val restored = next.posts.map { post ->
            if (post.id == event.postId) post.copy(isDeleted = false, canRecover = false) else post
        }
        return next.copy(posts = restored).reduction(ThreadEffectV2.Notify("已恢复"))
    }

    // ---------------------------------------------------------------------------------------------
    // Polls
    // ---------------------------------------------------------------------------------------------

    private fun togglePollOption(
        state: ThreadStateV2,
        event: ThreadEventV2.TogglePollOption,
    ): ThreadReductionV2 {
        if (!state.dialect.supportsPollVoting) return state.reduction()
        val post = state.post(event.postId) ?: return state.reduction()
        val poll = post.poll ?: return state.reduction()
        if (poll.closed) {
            return state.reduction(ThreadEffectV2.Notify("投票已结束"))
        }
        if (post.id in state.pollSubmitting) return state.reduction()
        val current = state.pollSelection(post)
        val next = when {
            poll.multiSelect -> if (event.optionId in current) {
                current - event.optionId
            } else {
                current + event.optionId
            }

            event.optionId in current -> emptySet()
            else -> setOf(event.optionId)
        }
        return state.copy(pollSelections = state.pollSelections + (post.id to next)).reduction()
    }

    private fun submitPollVote(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsPollVoting) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val poll = post.poll ?: return state.reduction()
        if (poll.closed) return state.reduction(ThreadEffectV2.Notify("投票已结束"))
        if (poll.name.isBlank()) {
            // The vote endpoint is keyed by `poll_name`; without it the request cannot be built.
            return state.reduction(ThreadEffectV2.Notify("该投票缺少服务器标识，无法投票"))
        }
        if (postId in state.pollSubmitting) return state.reduction()
        val selection = state.pollSelection(post)
        if (selection.isEmpty()) {
            return state.reduction(ThreadEffectV2.Notify("请先选择选项"))
        }
        val topicId = state.header?.topicId ?: return state.reduction()
        val next = state.copy(pollSubmitting = state.pollSubmitting + postId)
        return next.reduction(
            ThreadEffectV2.VotePoll(
                topicId = topicId,
                postId = postId,
                pollName = poll.name,
                optionIds = selection.toList(),
            ),
        )
    }

    private fun onPollVoteSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.PollVoteSettled,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val next = state.copy(
            posts = state.posts.replaced(post.copy(poll = event.poll)),
            pollSelections = state.pollSelections - event.postId,
            pollSubmitting = state.pollSubmitting - event.postId,
        )
        return next.reduction(ThreadEffectV2.Notify("已投票"))
    }

    private fun onPollVoteFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.PollVoteFailed,
    ): ThreadReductionV2 {
        // Roll back to the server's own votes: the optimistic checkmarks are dropped, the
        // reader's intent is not silently kept as if it had been accepted.
        return state.copy(
            pollSelections = state.pollSelections - event.postId,
            pollSubmitting = state.pollSubmitting - event.postId,
        ).reduction(ThreadEffectV2.Notify(event.message ?: "投票失败，已还原"))
    }

    // ---------------------------------------------------------------------------------------------
    // Reactions and accepted answers
    // ---------------------------------------------------------------------------------------------

    private fun toggleReaction(
        state: ThreadStateV2,
        event: ThreadEventV2.ToggleReaction,
    ): ThreadReductionV2 {
        if (event.reaction !in state.availableReactions) return state.reduction()
        val post = state.post(event.postId) ?: return state.reduction()
        val previous = post.myReaction
        val target = if (previous == event.reaction) null else event.reaction
        val updated = post.withReaction(previous, target)
        val topicId = state.header?.topicId ?: return state.reduction()
        return state.copy(posts = state.posts.replaced(updated)).reduction(
            ThreadEffectV2.SetReaction(
                topicId = topicId,
                postId = post.id,
                reaction = event.reaction,
                previous = previous,
            ),
        )
    }

    private fun onReactionSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.ReactionSettled,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(
                post.copy(reactions = event.reactions, myReaction = event.mine),
            ),
        ).reduction()
    }

    private fun onReactionFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.ReactionFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        // Undo exactly what the optimistic tap did: move the count back to the previous reaction.
        val reverted = post.withReaction(from = post.myReaction, to = event.previous)
        return state.copy(posts = state.posts.replaced(reverted)).reduction(
            ThreadEffectV2.Notify(event.message ?: "回应失败，已还原"),
        )
    }

    /**
     * Optimistically flip the floor's policy state, then ask the server.
     *
     * The button only exists for a permission the payload reported, so an event for a floor
     * without a policy is a no-op instead of a request the server would reject.
     */
    private fun togglePolicy(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val policy = post.policy ?: return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val accept = !policy.accepted
        if (accept && !policy.canAccept) return state.reduction()
        if (!accept && !policy.canRevoke) return state.reduction()
        val updated = post.copy(
            policy = policy.copy(accepted = accept, revoked = !accept),
        )
        return state.copy(posts = state.posts.replaced(updated)).reduction(
            ThreadEffectV2.SetPolicy(topicId = topicId, postId = postId, accepted = accept),
        )
    }

    private fun onPolicySettled(
        state: ThreadStateV2,
        event: ThreadEventV2.PolicySettled,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val policy = post.policy ?: return state.reduction()
        val updated = post.copy(
            policy = policy.copy(
                accepted = event.accepted,
                revoked = !event.accepted,
                // The server confirmed the state: the reciprocal action is now the allowed one.
                canAccept = !event.accepted,
                canRevoke = event.accepted,
            ),
        )
        return state.copy(posts = state.posts.replaced(updated)).reduction(
            ThreadEffectV2.Notify(if (event.accepted) "已接受约定" else "已撤销接受"),
        )
    }

    private fun onPolicyFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.PolicyFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val policy = post.policy ?: return state.reduction()
        // Roll the optimistic flip back to exactly what the payload said.
        val reverted = post.copy(
            policy = policy.copy(accepted = !policy.accepted, revoked = policy.accepted),
        )
        return state.copy(posts = state.posts.replaced(reverted)).reduction(
            ThreadEffectV2.Notify(event.message ?: "操作失败，已还原"),
        )
    }

    private fun toggleAcceptedAnswer(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canAcceptAnswer && !post.acceptedAnswer) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val accept = !post.acceptedAnswer
        val posts = state.posts.map { candidate ->
            when {
                candidate.id == postId -> candidate.copy(acceptedAnswer = accept)
                accept && candidate.acceptedAnswer -> candidate.copy(acceptedAnswer = false)
                else -> candidate
            }
        }
        return state.copy(posts = posts).reduction(
            ThreadEffectV2.SetAcceptedAnswer(topicId = topicId, postId = postId, accepted = accept),
        )
    }

    private fun onAcceptedAnswerSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.AcceptedAnswerSettled,
    ): ThreadReductionV2 {
        val posts = state.posts.map { post ->
            post.copy(acceptedAnswer = event.accepted && post.id == event.postId)
        }
        return state.copy(posts = posts).reduction(
            ThreadEffectV2.Notify(if (event.accepted) "已采纳答案" else "已取消采纳"),
        )
    }

    private fun onAcceptedAnswerFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.AcceptedAnswerFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val revert = !post.acceptedAnswer
        val posts = state.posts.map { candidate ->
            when {
                candidate.id == post.id -> candidate.copy(acceptedAnswer = revert)
                revert -> candidate
                else -> candidate
            }
        }
        return state.copy(posts = posts).reduction(
            ThreadEffectV2.Notify(event.message ?: "操作失败，已还原"),
        )
    }
}

/** Applies a reaction change to the local counts (the server settles the real ones). */
private fun ThreadPostV2.withReaction(from: String?, to: String?): ThreadPostV2 {
    if (from == to) return this
    val counts = reactions.associate { it.id to it.count }.toMutableMap()
    from?.let { counts[it] = ((counts[it] ?: 0) - 1).coerceAtLeast(0) }
    to?.let { counts[it] = (counts[it] ?: 0) + 1 }
    val next = counts
        .filterValues { it > 0 }
        .map { (id, count) -> ThreadReactionV2(id = id, count = count) }
        .sortedWith(compareByDescending<ThreadReactionV2> { it.count }.thenBy { it.id })
    return copy(reactions = next, myReaction = to)
}
