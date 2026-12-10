package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.BodyMarkup

/**
 * Post-level transitions: actions (like/save/report/delete/block/edit), poll votes, emoji
 * reactions and accepted answers.
 *
 * Every optimistic branch publishes the same deterministic transformation that its failure
 * event reverses, so a failed connector call never leaves a phantom count behind. Actions that
 * the source did not advertise (no reaction palette, no poll voting, no solved flags) are no-ops
 * with no effect, never a dead button.
 */
internal object ThreadReducerPost {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is ThreadEvent.ToggleLike -> toggleLike(state, event.postId)
        is ThreadEvent.LikeSettled -> onLikeSettled(state, event)
        is ThreadEvent.LikeFailed -> onLikeFailed(state, event)
        is ThreadEvent.ToggleSaved -> toggleSaved(state, event.postId)
        is ThreadEvent.SaveFailed -> onSaveFailed(state, event)
        is ThreadEvent.OpenMenu -> state.copy(menuPostId = event.postId).reduction()
        ThreadEvent.DismissMenu -> state.copy(menuPostId = null).reduction()
        ThreadEvent.ShareThread -> state.reduction(
            ThreadEffect.ShareThread(
                title = state.header?.title.orEmpty().ifBlank { "帖子" },
                link = state.header?.link.orEmpty(),
            ),
        )
        is ThreadEvent.CopyPostLink -> onCopyPostLink(state, event.postId)
        ThreadEvent.CopyThreadLink -> onCopyThreadLink(state)
        is ThreadEvent.BlockPost -> onBlockPost(state, event.postId)
        is ThreadEvent.BlockPostSucceeded -> state.reduction(
            ThreadEffect.Notify("已屏蔽本楼，重新加载后生效"),
        )
        is ThreadEvent.BlockPostFailed -> state.copy(menuPostId = null).reduction(
            ThreadEffect.Notify(event.message ?: "屏蔽本楼失败"),
        )
        is ThreadEvent.SharePost -> onSharePost(state, event.postId)
        is ThreadEvent.ReportPost -> onReportPost(state, event.postId)
        is ThreadEvent.BlockAuthor -> onBlockAuthor(state, event.postId)
        is ThreadEvent.BlockAuthorSucceeded -> onBlockAuthorSucceeded(state, event)
        is ThreadEvent.BlockAuthorFailed -> state.copy(menuPostId = null).reduction(
            ThreadEffect.Notify(event.message ?: "屏蔽失败"),
        )
        is ThreadEvent.EditPost -> onEditPost(state, event.postId)
        is ThreadEvent.RequestDeletePost -> onRequestDelete(state, event.postId)
        is ThreadEvent.ConfirmDeletePost -> onConfirmDelete(state, event.postId)
        ThreadEvent.DismissDelete -> state.copy(deleteTargetPostId = null).reduction()
        is ThreadEvent.DeleteSettled -> onDeleteSettled(state, event)
        is ThreadEvent.RecoverPost -> onRecoverPost(state, event.postId)
        is ThreadEvent.RecoverSettled -> onRecoverSettled(state, event)
        is ThreadEvent.TogglePollOption -> togglePollOption(state, event)
        is ThreadEvent.SubmitPollVote -> submitPollVote(state, event.postId)
        is ThreadEvent.PollVoteSettled -> onPollVoteSettled(state, event)
        is ThreadEvent.PollVoteFailed -> onPollVoteFailed(state, event)
        is ThreadEvent.ToggleReaction -> toggleReaction(state, event)
        is ThreadEvent.ReactionSettled -> onReactionSettled(state, event)
        is ThreadEvent.ReactionFailed -> onReactionFailed(state, event)
        // Palette / who-reacted / 踩 (own reducer: they either read a server list or mark an
        // action the server accepted, and share no arithmetic with the toggle above).
        is ThreadEvent.OpenReactionPalette,
        ThreadEvent.DismissReactionPalette,
        is ThreadEvent.OpenReactionUsers,
        ThreadEvent.DismissReactionUsers,
        is ThreadEvent.ReactionUsersLoaded,
        is ThreadEvent.ReactionUsersFailed,
        is ThreadEvent.DownvotePost,
        is ThreadEvent.PostDownvoted,
        is ThreadEvent.PostDownvoteFailed -> ThreadReactionReducer.reduce(state, event)
        // Q&A comments (`discourse-post-voting`), kept in their own reducer.
        is ThreadEvent.ToggleQaComments,
        is ThreadEvent.LoadMoreQaComments,
        is ThreadEvent.QaCommentsLoaded,
        is ThreadEvent.QaCommentsFailed,
        is ThreadEvent.QaCommentDraftChanged,
        is ThreadEvent.SubmitQaComment,
        is ThreadEvent.QaCommentCreated,
        is ThreadEvent.QaCommentCreateFailed,
        is ThreadEvent.VoteQaComment,
        is ThreadEvent.QaCommentVoteFailed -> ThreadVoteCommentsReducer.reduce(state, event)
        is ThreadEvent.TogglePolicy -> togglePolicy(state, event.postId)
        is ThreadEvent.PolicySettled -> onPolicySettled(state, event)
        is ThreadEvent.PolicyFailed -> onPolicyFailed(state, event)
        is ThreadEvent.ToggleAcceptedAnswer -> toggleAcceptedAnswer(state, event.postId)
        is ThreadEvent.AcceptedAnswerSettled -> onAcceptedAnswerSettled(state, event)
        is ThreadEvent.AcceptedAnswerFailed -> onAcceptedAnswerFailed(state, event)
        // Q&A post voting (`discourse-post-voting`).
        is ThreadEvent.VotePost,
        is ThreadEvent.PostVoteSettled,
        is ThreadEvent.PostVoteFailed -> ThreadVoteReducer.reduce(state, event)
        // Boost transitions (`discourse-boosts`).
        is ThreadEvent.OpenBoostComposer,
        ThreadEvent.DismissBoostComposer,
        is ThreadEvent.BoostTextChanged,
        ThreadEvent.SubmitBoost,
        is ThreadEvent.BoostSettled,
        is ThreadEvent.BoostFailed,
        is ThreadEvent.OpenBoostMenu,
        ThreadEvent.DismissBoostMenu,
        is ThreadEvent.RequestDeleteBoost,
        ThreadEvent.DismissDeleteBoost,
        is ThreadEvent.ConfirmDeleteBoost,
        is ThreadEvent.BoostDeleted,
        is ThreadEvent.BoostDeleteFailed,
        is ThreadEvent.OpenBoostFlag,
        ThreadEvent.DismissBoostFlag,
        is ThreadEvent.BoostFlagReasonsLoaded,
        is ThreadEvent.SubmitBoostFlag,
        is ThreadEvent.BoostFlagSettled,
        is ThreadEvent.BoostFlagFailed -> ThreadReducerBoost.reduce(state, event)
        else -> state.reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------------------------------

    private fun toggleLike(state: ThreadState, postId: String): ThreadReduction {
        if (!state.dialect.supportsLike) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val liked = !post.liked
        val updated = post.copy(
            liked = liked,
            likeCount = if (liked) post.likeCount + 1 else (post.likeCount - 1).coerceAtLeast(0),
        )
        val next = state.copy(posts = state.posts.replaced(updated))
        return next.reduction(
            ThreadEffect.SetLike(
                topicId = updated.topicId,
                postId = updated.id,
                liked = liked,
            ),
        )
    }

    private fun onLikeSettled(
        state: ThreadState,
        event: ThreadEvent.LikeSettled,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(post.copy(likeCount = event.count, liked = event.liked)),
        ).reduction()
    }

    private fun onLikeFailed(
        state: ThreadState,
        event: ThreadEvent.LikeFailed,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        val previous = post.copy(
            liked = !post.liked,
            likeCount = if (post.liked) (post.likeCount - 1).coerceAtLeast(0) else post.likeCount + 1,
        )
        return state.copy(posts = state.posts.replaced(previous)).reduction(
            ThreadEffect.Notify(event.message ?: "点赞失败，已还原"),
        )
    }

    private fun toggleSaved(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        val saved = !post.saved
        val updated = post.copy(saved = saved)
        val next = state.copy(posts = state.posts.replaced(updated))
        return next.reduction(
            ThreadEffect.SetSaved(postId = updated.id, saved = saved),
            ThreadEffect.Notify(if (saved) "已收藏" else "已取消收藏"),
        )
    }

    private fun onSaveFailed(
        state: ThreadState,
        event: ThreadEvent.SaveFailed,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(post.copy(saved = !post.saved)),
        ).reduction(ThreadEffect.Notify(event.message ?: "收藏失败，已还原"))
    }

    private fun onCopyPostLink(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        val link = post.link.ifBlank { state.header?.link.orEmpty() }
        if (link.isBlank()) return state.reduction(ThreadEffect.Notify("无可复制的链接"))
        // No success notice here: the clipboard write is an effect, and only the store knows
        // whether it landed. Claiming 「已复制」 in the reducer made a failed copy look done.
        return state.copy(menuPostId = null).reduction(ThreadEffect.CopyText(link))
    }

    private fun onCopyThreadLink(state: ThreadState): ThreadReduction {
        val link = state.header?.link.orEmpty()
        if (link.isBlank()) return state.reduction(ThreadEffect.Notify("这个主题没有可复制的链接"))
        return state.copy(menuPostId = null).reduction(ThreadEffect.CopyText(link))
    }

    /**
     * 屏蔽单楼 writes a POST-scoped rule with the server post id: that is the id the block
     * filter compares against `Comment.id` when the page is read again.
     */
    private fun onBlockPost(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        val sourceId = state.header?.sourceId?.takeIf { it.isNotBlank() }
            ?: return state.reduction(ThreadEffect.Notify("尚未加载帖子来源"))
        val target = post.serverPostId.takeIf { it.isNotBlank() } ?: post.id
        return state.copy(menuPostId = null)
            .reduction(ThreadEffect.BlockPost(sourceId, target))
    }

    private fun onSharePost(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        val link = post.link.ifBlank { state.header?.link.orEmpty() }
        return state.copy(menuPostId = null).reduction(
            ThreadEffect.ShareThread(
                title = state.header?.title.orEmpty().ifBlank { "帖子" },
                link = link,
            ),
        )
    }

    private fun onReportPost(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        if (!state.dialect.supportsReport || !post.canReport) return state.reduction()
        return state.copy(menuPostId = null).reduction(ThreadEffect.ReportPost(post.id))
    }

    private fun onBlockAuthor(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        return state.copy(menuPostId = null).reduction(
            ThreadEffect.BlockAuthor(post.authorId, post.authorName),
        )
    }

    /**
     * The local rule is written. The rows it hides stay on screen until the next load
     * because the window is already in memory; the banner says so instead of letting the
     * reader wonder why nothing changed.
     */
    private fun onBlockAuthorSucceeded(
        state: ThreadState,
        event: ThreadEvent.BlockAuthorSucceeded,
    ): ThreadReduction {
        val name = event.authorName.ifBlank { event.authorId }
        return state.reduction(
            ThreadEffect.Notify("已屏蔽 $name，重新加载后生效"),
        )
    }

    /**
     * 编辑 enters edit mode for one post: the dock prefills that post's text and its send
     * button becomes 保存. The menu closes in the same transition, and an already-open reply
     * draft is replaced because the composer has one buffer.
     *
     * The prefill is the post's *plain* text (`BodyMarkup.toPlainText`): the reader row
     * holds the rendered body (Discourse `cooked` HTML, Tieba markup), and the connector
     * wants composer syntax. Plain text is the honest common denominator — a rich body
     * loses its inline formatting rather than being re-sent as escaped HTML.
     */
    private fun onEditPost(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canEdit) return state.reduction()
        return state.copy(
            menuPostId = null,
            composer = state.composer.copy(
                expanded = true,
                text = BodyMarkup.toPlainText(post.body),
                replyToPostId = null,
                replyToName = null,
                quotePostId = null,
                quoteLabel = null,
                attachments = emptyList(),
                emojiOpen = false,
                error = null,
                draftStatus = DraftStatus.Idle,
                editingPostId = post.id,
            ),
        ).reduction()
    }

    private fun onRequestDelete(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canDelete) return state.reduction()
        return state.copy(menuPostId = null, deleteTargetPostId = post.id).reduction()
    }

    private fun onConfirmDelete(state: ThreadState, postId: String): ThreadReduction {
        if (state.deleteTargetPostId != postId) return state.reduction()
        return state.copy(deleteTargetPostId = null).reduction(ThreadEffect.DeletePost(postId))
    }

    private fun onDeleteSettled(
        state: ThreadState,
        event: ThreadEvent.DeleteSettled,
    ): ThreadReduction {
        if (event.message != null) {
            return state.reduction(ThreadEffect.Notify(event.message))
        }
        return state.copy(posts = state.posts.filterNot { it.id == event.postId }).reduction(
            ThreadEffect.Notify("已删除"),
        )
    }

    /**
     * 恢复 is only offered for a floor the server flagged deleted *and* recoverable, so an
     * event that arrives for any other row is a no-op rather than a request the server would
     * refuse.
     */
    private fun onRecoverPost(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.isDeleted || !post.canRecover) return state.reduction()
        if (postId in state.recoveringPostIds) return state.reduction()
        return state.copy(
            menuPostId = null,
            recoveringPostIds = state.recoveringPostIds + postId,
        ).reduction(ThreadEffect.RecoverPost(postId))
    }

    /**
     * The floor stays deleted on failure: the server's message is the only thing that changed,
     * and repainting the body would claim a restore that did not happen.
     */
    private fun onRecoverSettled(
        state: ThreadState,
        event: ThreadEvent.RecoverSettled,
    ): ThreadReduction {
        val next = state.copy(recoveringPostIds = state.recoveringPostIds - event.postId)
        if (event.message != null) return next.reduction(ThreadEffect.Notify(event.message))
        val restored = next.posts.map { post ->
            if (post.id == event.postId) post.copy(isDeleted = false, canRecover = false) else post
        }
        return next.copy(posts = restored).reduction(ThreadEffect.Notify("已恢复"))
    }

    // ---------------------------------------------------------------------------------------------
    // Polls
    // ---------------------------------------------------------------------------------------------

    private fun togglePollOption(
        state: ThreadState,
        event: ThreadEvent.TogglePollOption,
    ): ThreadReduction {
        if (!state.dialect.supportsPollVoting) return state.reduction()
        val post = state.post(event.postId) ?: return state.reduction()
        val poll = post.poll ?: return state.reduction()
        if (poll.closed) {
            return state.reduction(ThreadEffect.Notify("投票已结束"))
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

    private fun submitPollVote(state: ThreadState, postId: String): ThreadReduction {
        if (!state.dialect.supportsPollVoting) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val poll = post.poll ?: return state.reduction()
        if (poll.closed) return state.reduction(ThreadEffect.Notify("投票已结束"))
        if (poll.name.isBlank()) {
            // The vote endpoint is keyed by `poll_name`; without it the request cannot be built.
            return state.reduction(ThreadEffect.Notify("该投票缺少服务器标识，无法投票"))
        }
        if (postId in state.pollSubmitting) return state.reduction()
        val selection = state.pollSelection(post)
        if (selection.isEmpty()) {
            return state.reduction(ThreadEffect.Notify("请先选择选项"))
        }
        val topicId = state.header?.topicId ?: return state.reduction()
        val next = state.copy(pollSubmitting = state.pollSubmitting + postId)
        return next.reduction(
            ThreadEffect.VotePoll(
                topicId = topicId,
                postId = postId,
                pollName = poll.name,
                optionIds = selection.toList(),
            ),
        )
    }

    private fun onPollVoteSettled(
        state: ThreadState,
        event: ThreadEvent.PollVoteSettled,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        val next = state.copy(
            posts = state.posts.replaced(post.copy(poll = event.poll)),
            pollSelections = state.pollSelections - event.postId,
            pollSubmitting = state.pollSubmitting - event.postId,
        )
        return next.reduction(ThreadEffect.Notify("已投票"))
    }

    private fun onPollVoteFailed(
        state: ThreadState,
        event: ThreadEvent.PollVoteFailed,
    ): ThreadReduction {
        // Roll back to the server's own votes: the optimistic checkmarks are dropped, the
        // reader's intent is not silently kept as if it had been accepted.
        return state.copy(
            pollSelections = state.pollSelections - event.postId,
            pollSubmitting = state.pollSubmitting - event.postId,
        ).reduction(ThreadEffect.Notify(event.message ?: "投票失败，已还原"))
    }

    // ---------------------------------------------------------------------------------------------
    // Reactions and accepted answers
    // ---------------------------------------------------------------------------------------------

    private fun toggleReaction(
        state: ThreadState,
        event: ThreadEvent.ToggleReaction,
    ): ThreadReduction {
        if (event.reaction !in state.availableReactions) return state.reduction()
        val post = state.post(event.postId) ?: return state.reduction()
        val previous = post.myReaction
        val target = if (previous == event.reaction) null else event.reaction
        val updated = post.withReaction(previous, target)
        val topicId = state.header?.topicId ?: return state.reduction()
        return state.copy(posts = state.posts.replaced(updated)).reduction(
            ThreadEffect.SetReaction(
                topicId = topicId,
                postId = post.id,
                reaction = event.reaction,
                previous = previous,
            ),
        )
    }

    private fun onReactionSettled(
        state: ThreadState,
        event: ThreadEvent.ReactionSettled,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(
                post.copy(reactions = event.reactions, myReaction = event.mine),
            ),
        ).reduction()
    }

    private fun onReactionFailed(
        state: ThreadState,
        event: ThreadEvent.ReactionFailed,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        // Undo exactly what the optimistic tap did: move the count back to the previous reaction.
        val reverted = post.withReaction(from = post.myReaction, to = event.previous)
        return state.copy(posts = state.posts.replaced(reverted)).reduction(
            ThreadEffect.Notify(event.message ?: "回应失败，已还原"),
        )
    }

    /**
     * Optimistically flip the floor's policy state, then ask the server.
     *
     * The button only exists for a permission the payload reported, so an event for a floor
     * without a policy is a no-op instead of a request the server would reject.
     */
    private fun togglePolicy(state: ThreadState, postId: String): ThreadReduction {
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
            ThreadEffect.SetPolicy(topicId = topicId, postId = postId, accepted = accept),
        )
    }

    private fun onPolicySettled(
        state: ThreadState,
        event: ThreadEvent.PolicySettled,
    ): ThreadReduction {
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
            ThreadEffect.Notify(if (event.accepted) "已接受约定" else "已撤销接受"),
        )
    }

    private fun onPolicyFailed(
        state: ThreadState,
        event: ThreadEvent.PolicyFailed,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        val policy = post.policy ?: return state.reduction()
        // Roll the optimistic flip back to exactly what the payload said.
        val reverted = post.copy(
            policy = policy.copy(accepted = !policy.accepted, revoked = policy.accepted),
        )
        return state.copy(posts = state.posts.replaced(reverted)).reduction(
            ThreadEffect.Notify(event.message ?: "操作失败，已还原"),
        )
    }

    private fun toggleAcceptedAnswer(state: ThreadState, postId: String): ThreadReduction {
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
            ThreadEffect.SetAcceptedAnswer(topicId = topicId, postId = postId, accepted = accept),
        )
    }

    private fun onAcceptedAnswerSettled(
        state: ThreadState,
        event: ThreadEvent.AcceptedAnswerSettled,
    ): ThreadReduction {
        val posts = state.posts.map { post ->
            post.copy(acceptedAnswer = event.accepted && post.id == event.postId)
        }
        return state.copy(posts = posts).reduction(
            ThreadEffect.Notify(if (event.accepted) "已采纳答案" else "已取消采纳"),
        )
    }

    private fun onAcceptedAnswerFailed(
        state: ThreadState,
        event: ThreadEvent.AcceptedAnswerFailed,
    ): ThreadReduction {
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
            ThreadEffect.Notify(event.message ?: "操作失败，已还原"),
        )
    }
}

/** Applies a reaction change to the local counts (the server settles the real ones). */
private fun ThreadPost.withReaction(from: String?, to: String?): ThreadPost {
    if (from == to) return this
    val counts = reactions.associate { it.id to it.count }.toMutableMap()
    from?.let { counts[it] = ((counts[it] ?: 0) - 1).coerceAtLeast(0) }
    to?.let { counts[it] = (counts[it] ?: 0) + 1 }
    val next = counts
        .filterValues { it > 0 }
        .map { (id, count) -> ThreadReaction(id = id, count = count) }
        .sortedWith(compareByDescending<ThreadReaction> { it.count }.thenBy { it.id })
    return copy(reactions = next, myReaction = to)
}
