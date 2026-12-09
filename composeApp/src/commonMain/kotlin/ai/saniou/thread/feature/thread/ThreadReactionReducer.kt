package ai.saniou.thread.feature.thread

/**
 * Reaction-side transitions extracted from [ThreadReducerPost]: the palette trigger, the
 * who-reacted panel and Tieba's 踩.
 *
 * These stay in their own reducer because they share one property: the server's read payload
 * never says whether *this* reader gave the reaction, so every branch either reads a real
 * server list or marks an action the server already accepted. No branch invents a count.
 */
internal object ThreadReactionReducer {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is ThreadEvent.OpenReactionPalette -> openPalette(state, event.postId)
        ThreadEvent.DismissReactionPalette -> state.copy(reactionPalettePostId = null).reduction()
        is ThreadEvent.OpenReactionUsers -> openUsers(state, event.postId)
        ThreadEvent.DismissReactionUsers -> dismissUsers(state)
        is ThreadEvent.ReactionUsersLoaded -> onUsersLoaded(state, event)
        is ThreadEvent.ReactionUsersFailed -> onUsersFailed(state, event)
        is ThreadEvent.DownvotePost -> downvote(state, event.postId)
        is ThreadEvent.PostDownvoted -> onDownvoted(state, event.postId)
        is ThreadEvent.PostDownvoteFailed -> onDownvoteFailed(state, event)
        else -> state.reduction()
    }

    /**
     * A long press on the like button opens the palette, like the reference action bar.
     *
     * The event is ignored when the site advertised no palette: a source without
     * `discourse-reactions` must not grow an empty popup from a gesture.
     */
    private fun openPalette(state: ThreadState, postId: String): ThreadReduction {
        if (state.availableReactions.isEmpty()) return state.reduction()
        if (state.post(postId) == null) return state.reduction()
        return state.copy(reactionPalettePostId = postId).reduction()
    }

    private fun openUsers(state: ThreadState, postId: String): ThreadReduction {
        // The palette list is the real gate: a site without `valid_reactions` has nobody to
        // list, regardless of what a generic “post reactions” capability says.
        if (state.availableReactions.isEmpty()) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val panel = state.reactionUsers.copy(
            targetPostId = postId,
            groups = emptyList(),
            loading = true,
            error = null,
        )
        return state.copy(reactionUsers = panel).reduction(
            ThreadEffect.LoadReactionUsers(topicId, post.id),
        )
    }

    private fun dismissUsers(state: ThreadState): ThreadReduction =
        state.copy(reactionUsers = state.reactionUsers.copy(targetPostId = null)).reduction()

    private fun onUsersLoaded(
        state: ThreadState,
        event: ThreadEvent.ReactionUsersLoaded,
    ): ThreadReduction {
        // A late response for a panel the reader already closed must not reopen it.
        if (state.reactionUsers.targetPostId != event.postId) return state.reduction()
        return state.copy(
            reactionUsers = state.reactionUsers.copy(
                groups = event.groups,
                loading = false,
                error = null,
            ),
        ).reduction()
    }

    private fun onUsersFailed(
        state: ThreadState,
        event: ThreadEvent.ReactionUsersFailed,
    ): ThreadReduction {
        if (state.reactionUsers.targetPostId != event.postId) return state.reduction()
        return state.copy(
            reactionUsers = state.reactionUsers.copy(
                loading = false,
                error = event.message ?: "回应人加载失败",
            ),
        ).reduction()
    }

    private fun downvote(state: ThreadState, postId: String): ThreadReduction {
        if (!state.dialect.supportsDownvote) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        if (post.downvoted) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        // The count is the last server-reported `disagreeCount`; the ack carries no number, so
        // only the action state changes here and the count waits for the next read.
        val updated = post.copy(downvoted = true)
        return state.copy(posts = state.posts.replaced(updated)).reduction(
            ThreadEffect.SetPostDownvote(topicId, post.id),
        )
    }

    private fun onDownvoted(state: ThreadState, postId: String): ThreadReduction {
        val post = state.post(postId) ?: return state.reduction()
        // The server accepted the call; the optimistic mark stays. No count is bumped.
        return state.copy(posts = state.posts.replaced(post.copy(downvoted = true))).reduction()
    }

    private fun onDownvoteFailed(
        state: ThreadState,
        event: ThreadEvent.PostDownvoteFailed,
    ): ThreadReduction {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(posts = state.posts.replaced(post.copy(downvoted = false))).reduction(
            ThreadEffect.Notify(event.message ?: "点踩失败"),
        )
    }
}
