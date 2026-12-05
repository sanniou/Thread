package ai.saniou.thread.v2.thread

/**
 * Boost transitions (`discourse-boosts`).
 *
 * The rules this file enforces:
 *
 * - **Nothing is written locally before the server answers.** The composer keeps its text
 *   while the request is in flight and a failure keeps it too, so a rejected boost never
 *   costs the reader what they typed.
 * - **A row exists only when the server sent one.** [ThreadEventV2.BoostSettled] with a null
 *   boost is the plugin's `{success:"OK"}` acknowledgement: the sheet closes and the reader is
 *   told to refresh. Appending a locally-invented row would print a boost nobody can delete
 *   or flag, with an id the server never issued.
 * - **Permissions are the server's, not derived from authorship.** `canDelete`/`canFlag` come
 *   from each row; the menu only offers what those flags allow. A boost the reader already
 *   flagged offers no flag action, because the server reported `user_flag_status > 0`.
 * - **A source without the connector is a no-op**, not a dead button: every entry point is
 *   gated on [ThreadStateV2.canAddBoost] and on [ThreadDialectV2.supportsBoost].
 */
internal object ThreadReducerBoostV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.OpenBoostComposer -> openComposer(state, event.postId)
        ThreadEventV2.DismissBoostComposer -> state.copy(
            boostComposer = state.boostComposer.copy(postId = "", sending = false, error = null),
        ).reduction()

        is ThreadEventV2.BoostTextChanged -> onTextChanged(state, event.text)
        ThreadEventV2.SubmitBoost -> onSubmit(state)
        is ThreadEventV2.BoostSettled -> onSettled(state, event)
        is ThreadEventV2.BoostFailed -> onFailed(state, event)
        is ThreadEventV2.OpenBoostMenu -> state.copy(boostMenuId = event.ref.boostId).reduction()
        ThreadEventV2.DismissBoostMenu -> state.copy(boostMenuId = null).reduction()
        is ThreadEventV2.RequestDeleteBoost -> state.copy(
            boostMenuId = null,
            boostDeleteTarget = event.ref,
        ).reduction()

        ThreadEventV2.DismissDeleteBoost -> state.copy(boostDeleteTarget = null).reduction()
        is ThreadEventV2.ConfirmDeleteBoost -> onConfirmDelete(state, event.ref)
        is ThreadEventV2.BoostDeleted -> onDeleted(state, event.ref)
        is ThreadEventV2.BoostDeleteFailed -> onDeleteFailed(state, event)
        is ThreadEventV2.OpenBoostFlag -> state.copy(
            boostMenuId = null,
            boostFlagTarget = event.ref,
            boostFlagSending = false,
            boostFlagError = null,
            // Cleared before the fetch so a previous target's reasons can never be sent for
            // this one; the sheet shows its loading note meanwhile.
            boostFlagReasons = emptyList(),
            boostFlagReasonsLoading = true,
        ).reduction(ThreadEffectV2.LoadBoostFlagReasons)

        ThreadEventV2.DismissBoostFlag -> state.copy(
            boostFlagTarget = null,
            boostFlagSending = false,
            boostFlagError = null,
            boostFlagReasons = emptyList(),
            boostFlagReasonsLoading = false,
        ).reduction()

        is ThreadEventV2.BoostFlagReasonsLoaded -> state.copy(
            // Ignored when the sheet already closed: a late answer must not repopulate a list
            // the reader can no longer see, nor reopen anything.
            boostFlagReasons = if (state.boostFlagTarget == null) state.boostFlagReasons else event.reasons,
            boostFlagReasonsLoading = false,
        ).reduction()
        is ThreadEventV2.SubmitBoostFlag -> state.copy(
            // The sheet stays open: a failure must show the server's text next to the reason
            // the reader picked, and a success closes it from [onFlagSettled].
            boostFlagSending = true,
            boostFlagError = null,
        ).reduction(
            ThreadEffectV2.FlagBoost(
                postId = event.ref.postId,
                boostId = event.ref.boostId,
                flagTypeId = event.flagTypeId,
                message = event.message?.trim()?.takeIf(String::isNotBlank),
            ),
        )

        is ThreadEventV2.BoostFlagSettled -> onFlagSettled(state, event)
        is ThreadEventV2.BoostFlagFailed -> state.copy(
            boostFlagSending = false,
            boostFlagError = event.message ?: "举报失败",
        ).reduction()

        else -> state.reduction()
    }

    private fun openComposer(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!state.canAddBoost(post)) return state.reduction()
        // Re-opening the sheet for the same floor keeps the draft; another floor starts blank
        // so a half-written boost for post A is never sent to post B.
        val previous = state.boostComposer
        val draft = if (previous.postId == postId) previous.text else ""
        return state.copy(
            boostComposer = BoostComposerV2(postId = postId, text = draft),
        ).reduction()
    }

    private fun onTextChanged(state: ThreadStateV2, text: String): ThreadReductionV2 {
        val composer = state.boostComposer
        if (!composer.open) return state.reduction()
        return state.copy(
            boostComposer = composer.copy(text = text, error = null),
        ).reduction()
    }

    private fun onSubmit(state: ThreadStateV2): ThreadReductionV2 {
        val composer = state.boostComposer
        if (!composer.open || !composer.canSubmit) return state.reduction()
        val post = state.post(composer.postId) ?: return state.reduction()
        // A submit for a floor the server no longer allows is dropped rather than sent: the
        // server would reject it anyway, and this keeps the reason visible to the reader.
        if (!state.canAddBoost(post)) {
            return state.copy(
                boostComposer = composer.copy(error = "当前楼层不能发送 Boost"),
            ).reduction()
        }
        return state.copy(
            boostComposer = composer.copy(sending = true, error = null),
        ).reduction(ThreadEffectV2.CreateBoost(postId = post.id, raw = composer.text.trim()))
    }

    private fun onSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.BoostSettled,
    ): ThreadReductionV2 {
        val boost = event.boost
        val closed = state.copy(
            boostComposer = BoostComposerV2(),
            // The plugin allows one boost per post per user; a confirmed row means the entry
            // point must disappear even before the next read. The server's own `can_boost` is
            // still authoritative on the next load.
            posts = if (boost != null) {
                state.posts.replacedBoostFlag(event.postId) { post ->
                    post.copy(
                        boosts = post.boosts + boost,
                        canBoost = false,
                    )
                }
            } else {
                state.posts
            },
        )
        return if (boost != null) {
            closed.reduction(ThreadEffectV2.Notify("Boost 已发布"))
        } else {
            // The server accepted the write but returned no row. Saying "published" and then
            // showing nothing would look like a lost boost; the reader is told the truth.
            closed.reduction(ThreadEffectV2.Notify("已发布，刷新后可见"))
        }
    }

    private fun onFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.BoostFailed,
    ): ThreadReductionV2 {
        val composer = state.boostComposer
        if (!composer.open) return state.reduction(ThreadEffectV2.Notify(event.message))
        return state.copy(
            boostComposer = composer.copy(
                sending = false,
                // The text stays so the reader can fix and retry; the error is shown in the
                // sheet, not only in a toast that a scrolled page would miss.
                text = if (event.keepDraft) composer.text else "",
                error = event.message,
            ),
        ).reduction()
    }

    private fun onConfirmDelete(state: ThreadStateV2, ref: BoostRefV2): ThreadReductionV2 {
        val boost = state.boost(ref) ?: return state.copy(boostDeleteTarget = null).reduction()
        if (!boost.canDelete) {
            // The server said this reader may not delete it: report that instead of sending a
            // request that would come back 403.
            return state.copy(boostDeleteTarget = null).reduction(
                ThreadEffectV2.Notify("不能删除这条 Boost"),
            )
        }
        return state.copy(
            boostDeleteTarget = null,
            boostDeleting = state.boostDeleting + boost.id,
        ).reduction(ThreadEffectV2.DeleteBoost(postId = ref.postId, boostId = boost.id))
    }

    private fun onDeleted(state: ThreadStateV2, ref: BoostRefV2): ThreadReductionV2 {
        val post = state.post(ref.postId) ?: return state.reduction()
        val remaining = post.boosts.filterNot { it.id == ref.boostId }
        if (remaining.size == post.boosts.size) {
            // Already gone (a refresh dropped it): only clear the in-flight marker.
            return state.copy(boostDeleting = state.boostDeleting - ref.boostId).reduction()
        }
        return state.copy(
            posts = state.posts.replacedBoostFlag(ref.postId) { current ->
                current.copy(
                    boosts = current.boosts.filterNot { it.id == ref.boostId },
                    // Deleting the reader's own boost frees the slot again, so the entry point
                    // comes back. Another user's boost never removed the slot in the first
                    // place, so its deletion must not grant one.
                    canBoost = current.canBoost || boostWasOwn(state, ref),
                )
            },
            boostDeleting = state.boostDeleting - ref.boostId,
        ).reduction(ThreadEffectV2.Notify("Boost 已删除"))
    }

    /**
     * Whether the deleted boost was the reader's own.
     *
     * The state has no current-user id, so authorship is read from what the server already
     * told us: a boost the reader may delete but not flag is their own (`can_flag` is false for
     * own boosts in the plugin). That is an inference, so it is kept in one place and only used
     * to *restore* an entry point the server had already allowed before the delete.
     */
    private fun boostWasOwn(state: ThreadStateV2, ref: BoostRefV2): Boolean {
        val boost = state.boost(ref) ?: return false
        return boost.canDelete && !boost.canFlag
    }

    private fun onDeleteFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.BoostDeleteFailed,
    ): ThreadReductionV2 = state.copy(
        boostDeleting = state.boostDeleting - event.ref.boostId,
    ).reduction(ThreadEffectV2.Notify(event.message ?: "删除 Boost 失败"))

    private fun onFlagSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.BoostFlagSettled,
    ): ThreadReductionV2 {
        val current = state.boost(event.ref) ?: return state.reduction()
        val updated = event.boost ?: current.copy(
            // The flag itself is confirmed; the re-read is not. `user_flag_status` is set to
            // the flag type the server accepted, and `canFlag` is cleared because a second flag
            // for the same boost is not offered by the plugin.
            canFlag = false,
            userFlagStatus = event.flagTypeId,
        )
        return state.copy(
            boostFlagTarget = null,
            boostFlagSending = false,
            boostFlagError = null,
            posts = state.posts.replacedBoostFlag(event.ref.postId) { post ->
                post.copy(
                    boosts = post.boosts.map { if (it.id == updated.id) updated else it },
                )
            },
        ).reduction(ThreadEffectV2.Notify("已举报这条 Boost"))
    }
}

/**
 * Replaces one post's boost list through [transform], leaving every other post untouched.
 *
 * Kept here (rather than as a general list helper) because a boost edit is always scoped to
 * exactly one floor: a global map would silently rewrite a post that is no longer loaded.
 */
private fun List<ThreadPostV2>.replacedBoostFlag(
    postId: String,
    transform: (ThreadPostV2) -> ThreadPostV2,
): List<ThreadPostV2> = map { post -> if (post.id == postId) transform(post) else post }
