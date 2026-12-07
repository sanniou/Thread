package ai.saniou.thread.v2.thread

/**
 * Reaction-side transitions extracted from [ThreadReducerPostV2]: the palette trigger, the
 * who-reacted panel and Tieba's 踩.
 *
 * These stay in their own reducer because they share one property: the server's read payload
 * never says whether *this* reader gave the reaction, so every branch either reads a real
 * server list or marks an action the server already accepted. No branch invents a count.
 */
internal object ThreadReactionReducerV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.OpenReactionPalette -> openPalette(state, event.postId)
        ThreadEventV2.DismissReactionPalette -> state.copy(reactionPalettePostId = null).reduction()
        is ThreadEventV2.OpenReactionUsers -> openUsers(state, event.postId)
        ThreadEventV2.DismissReactionUsers -> dismissUsers(state)
        is ThreadEventV2.ReactionUsersLoaded -> onUsersLoaded(state, event)
        is ThreadEventV2.ReactionUsersFailed -> onUsersFailed(state, event)
        is ThreadEventV2.DownvotePost -> downvote(state, event.postId)
        is ThreadEventV2.PostDownvoted -> onDownvoted(state, event.postId)
        is ThreadEventV2.PostDownvoteFailed -> onDownvoteFailed(state, event)
        else -> state.reduction()
    }

    /**
     * A long press on the like button opens the palette, like the reference action bar.
     *
     * The event is ignored when the site advertised no palette: a source without
     * `discourse-reactions` must not grow an empty popup from a gesture.
     */
    private fun openPalette(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (state.availableReactions.isEmpty()) return state.reduction()
        if (state.post(postId) == null) return state.reduction()
        return state.copy(reactionPalettePostId = postId).reduction()
    }

    private fun openUsers(state: ThreadStateV2, postId: String): ThreadReductionV2 {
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
            ThreadEffectV2.LoadReactionUsers(topicId, post.id),
        )
    }

    private fun dismissUsers(state: ThreadStateV2): ThreadReductionV2 =
        state.copy(reactionUsers = state.reactionUsers.copy(targetPostId = null)).reduction()

    private fun onUsersLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.ReactionUsersLoaded,
    ): ThreadReductionV2 {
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
        state: ThreadStateV2,
        event: ThreadEventV2.ReactionUsersFailed,
    ): ThreadReductionV2 {
        if (state.reactionUsers.targetPostId != event.postId) return state.reduction()
        return state.copy(
            reactionUsers = state.reactionUsers.copy(
                loading = false,
                error = event.message ?: "回应人加载失败",
            ),
        ).reduction()
    }

    private fun downvote(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsDownvote) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        if (post.downvoted) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        // The count is the last server-reported `disagreeCount`; the ack carries no number, so
        // only the action state changes here and the count waits for the next read.
        val updated = post.copy(downvoted = true)
        return state.copy(posts = state.posts.replaced(updated)).reduction(
            ThreadEffectV2.SetPostDownvote(topicId, post.id),
        )
    }

    private fun onDownvoted(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        // The server accepted the call; the optimistic mark stays. No count is bumped.
        return state.copy(posts = state.posts.replaced(post.copy(downvoted = true))).reduction()
    }

    private fun onDownvoteFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.PostDownvoteFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(posts = state.posts.replaced(post.copy(downvoted = false))).reduction(
            ThreadEffectV2.Notify(event.message ?: "点踩失败"),
        )
    }
}
