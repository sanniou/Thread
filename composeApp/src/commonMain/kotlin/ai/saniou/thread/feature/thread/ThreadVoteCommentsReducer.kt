package ai.saniou.thread.feature.thread

/**
 * Q&A comments under one answer (`discourse-post-voting` comments).
 *
 * The panel is per answer and survives collapsing, so reopening does not refetch what the
 * server already returned. A page is only requested when the reader opens an answer that was
 * never loaded, or asks for more; the next cursor is the last real comment id, never a guessed
 * offset.
 */
internal object ThreadVoteCommentsReducer {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is ThreadEvent.ToggleQaComments -> toggle(state, event.postId)
        is ThreadEvent.LoadMoreQaComments -> loadMore(state, event.postId)
        is ThreadEvent.QaCommentsLoaded -> onLoaded(state, event)
        is ThreadEvent.QaCommentsFailed -> onFailed(state, event)
        is ThreadEvent.QaCommentDraftChanged -> draft(state, event.text)
        is ThreadEvent.SubmitQaComment -> submit(state, event.postId)
        is ThreadEvent.QaCommentCreated -> onCreated(state, event)
        is ThreadEvent.QaCommentCreateFailed -> onCreateFailed(state, event)
        is ThreadEvent.VoteQaComment -> vote(state, event)
        is ThreadEvent.QaCommentVoteFailed -> onVoteFailed(state, event)
        else -> state.reduction()
    }

    private fun toggle(state: ThreadState, postId: String): ThreadReduction {
        if (!state.dialect.supportsPostVoting) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        if (post.voting == null) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val panel = state.qaComments
        if (panel.targetPostId == postId) {
            return state.copy(qaComments = panel.copy(targetPostId = null)).reduction()
        }
        val opened = panel.copy(targetPostId = postId, error = null)
        // Already loaded (even an empty first page) is not fetched again.
        if (postId in panel.byPost) {
            return state.copy(qaComments = opened).reduction()
        }
        val page = panel.commentsOf(postId).copy(loading = true, error = null)
        return state.copy(
            qaComments = opened.copy(byPost = opened.byPost + (postId to page)),
        ).reduction(
            ThreadEffect.LoadQaComments(topicId, post.id, lastCommentId = 0L, append = false),
        )
    }

    private fun loadMore(state: ThreadState, postId: String): ThreadReduction {
        val topicId = state.header?.topicId ?: return state.reduction()
        val panel = state.qaComments
        val page = panel.commentsOf(postId)
        if (page.loading) return state.reduction()
        // No cursor means either the first page failed (retry from 0) or the server said the
        // list ended. Only the first case may ask again; an ended list stays ended.
        val append = page.nextCursor != null
        if (!append && page.comments.isNotEmpty()) return state.reduction()
        return state.copy(
            qaComments = panel.update(postId) { it.copy(loading = true, error = null) },
        ).reduction(
            ThreadEffect.LoadQaComments(
                topicId = topicId,
                postId = postId,
                lastCommentId = page.nextCursor ?: 0L,
                append = append,
            ),
        )
    }

    private fun onLoaded(
        state: ThreadState,
        event: ThreadEvent.QaCommentsLoaded,
    ): ThreadReduction {
        val panel = state.qaComments
        val current = panel.commentsOf(event.postId)
        val rows = if (event.append) current.comments + event.comments else event.comments
        val next = current.copy(
            comments = rows.distinctBy { it.id },
            // A non-empty batch only says "ask again with the last id"; an empty batch is the
            // only honest end the endpoint gives us.
            nextCursor = if (event.hasMore) rows.lastOrNull()?.id else null,
            loading = false,
            error = null,
        )
        return state.copy(
            qaComments = panel.copy(byPost = panel.byPost + (event.postId to next)),
        ).reduction()
    }

    private fun onFailed(
        state: ThreadState,
        event: ThreadEvent.QaCommentsFailed,
    ): ThreadReduction {
        val panel = state.qaComments
        return state.copy(
            qaComments = panel.update(event.postId) {
                it.copy(loading = false, error = event.message ?: "评论加载失败")
            },
        ).reduction()
    }

    private fun draft(state: ThreadState, text: String): ThreadReduction {
        val target = state.qaComments.targetPostId ?: return state.reduction()
        val panel = state.qaComments
        return state.copy(
            qaComments = panel.copy(drafts = panel.drafts + (target to text)),
        ).reduction()
    }

    private fun submit(state: ThreadState, postId: String): ThreadReduction {
        val panel = state.qaComments
        if (postId in panel.sending) return state.reduction()
        val raw = panel.draftOf(postId).trim()
        if (raw.isEmpty()) return state.reduction()
        if (state.post(postId)?.voting == null) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        return state.copy(
            qaComments = panel.copy(sending = panel.sending + postId, error = null),
        ).reduction(
            ThreadEffect.CreateQaComment(topicId, postId, raw),
        )
    }

    private fun onCreated(
        state: ThreadState,
        event: ThreadEvent.QaCommentCreated,
    ): ThreadReduction {
        val panel = state.qaComments
        val page = panel.commentsOf(event.postId)
        val next = page.copy(
            comments = (page.comments + event.comment).distinctBy { it.id },
            error = null,
        )
        return state.copy(
            qaComments = panel.copy(
                byPost = panel.byPost + (event.postId to next),
                drafts = panel.drafts + (event.postId to ""),
                sending = panel.sending - event.postId,
            ),
        ).reduction()
    }

    private fun onCreateFailed(
        state: ThreadState,
        event: ThreadEvent.QaCommentCreateFailed,
    ): ThreadReduction {
        val panel = state.qaComments
        // The draft stays: the reader's text is not lost to a transient failure.
        return state.copy(
            qaComments = panel.copy(
                sending = panel.sending - event.postId,
                error = event.message ?: "评论发送失败",
            ),
        ).reduction()
    }

    private fun vote(state: ThreadState, event: ThreadEvent.VoteQaComment): ThreadReduction {
        val panel = state.qaComments
        val page = panel.commentsOf(event.postId)
        val comment = page.comments.firstOrNull { it.id == event.commentId }
            ?: return state.reduction()
        if (comment.userVoted == event.vote) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val updated = comment.withVote(event.vote)
        return state.copy(
            qaComments = panel.update(event.postId) {
                it.copy(comments = it.comments.map { row -> if (row.id == updated.id) updated else row })
            },
        ).reduction(
            ThreadEffect.VoteQaComment(
                topicId = topicId,
                postId = event.postId,
                commentId = event.commentId,
                vote = event.vote,
            ),
        )
    }

    private fun onVoteFailed(
        state: ThreadState,
        event: ThreadEvent.QaCommentVoteFailed,
    ): ThreadReduction {
        val panel = state.qaComments
        return state.copy(
            qaComments = panel.update(event.postId) { page ->
                page.copy(
                    comments = page.comments.map { row ->
                        // Undo exactly one toggle; the failure carries no previous snapshot,
                        // and comments only have like/unlike.
                        if (row.id == event.commentId) row.withVote(!row.userVoted) else row
                    },
                )
            },
        ).reduction(ThreadEffect.Notify(event.message ?: "评论点赞失败，已还原"))
    }

    private fun ThreadQaCommentsState.update(
        postId: String,
        block: (ThreadQaComments) -> ThreadQaComments,
    ): ThreadQaCommentsState =
        copy(byPost = byPost + (postId to block(commentsOf(postId))))

    private fun ThreadQaComment.withVote(vote: Boolean): ThreadQaComment {
        if (userVoted == vote) return this
        val delta = if (vote) 1 else -1
        return copy(
            voteCount = (voteCount + delta).coerceAtLeast(0),
            userVoted = vote,
        )
    }
}
