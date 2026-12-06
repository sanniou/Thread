package ai.saniou.thread.v2.profile

/**
 * Owner-only moderation queue and the local stat-chip preference.
 *
 * Kept apart from [ProfileSectionReducerV2] so the section reducer keeps its size and the two
 * concerns do not leak into each other: the queue is a server read the owner alone may make, the
 * stat preference never leaves the device.
 */
internal object ProfileExtrasReducerV2 {

    // ---- Owner moderation queue ---------------------------------------------------------------

    /**
     * Opens the queue and performs the read.
     *
     * Guards on `canViewPendingPosts`: the server refuses another user's queue, so a stray event
     * on a third-party profile must not even attempt the request.
     */
    fun onOpenPendingPosts(state: ProfileStateV2): ProfileReductionV2 {
        if (!state.showsPendingPosts) return state.reduction()
        if (state.pending.phase == ProfileSectionPhaseV2.Loading) return state.reduction()
        return state.copy(
            pending = state.pending.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
        ).reduction(ProfileEffectV2.LoadPendingPosts(state.sourceId, state.userId))
    }

    fun onPendingPostsLoaded(
        state: ProfileStateV2,
        posts: List<PendingPostV2>,
    ): ProfileReductionV2 = state.copy(
        pending = ProfilePendingListV2(
            items = posts,
            phase = ProfileSectionPhaseV2.Ready,
            error = null,
            withdrawingId = null,
        ),
    ).reduction()

    fun onPendingPostsFailed(state: ProfileStateV2, message: String): ProfileReductionV2 =
        state.copy(
            pending = state.pending.copy(
                phase = if (state.pending.items.isEmpty()) {
                    ProfileSectionPhaseV2.Error
                } else {
                    ProfileSectionPhaseV2.Ready
                },
                error = message.ifBlank { "加载待审内容失败" },
                withdrawingId = null,
            ),
        ).reduction()

    /**
     * Withdraws one row.
     *
     * The row is *not* removed optimistically: the queue is server state and only the server's
     * answer proves the post is gone. A second tap while one withdraw is in flight is ignored so
     * two rows cannot show a spinner for the same reviewable.
     */
    fun onWithdrawPendingPost(
        state: ProfileStateV2,
        reviewableId: String,
    ): ProfileReductionV2 {
        if (!state.showsPendingPosts) return state.reduction()
        if (state.pending.withdrawingId != null) return state.reduction()
        val row = state.pending.items.firstOrNull { it.id == reviewableId }
            ?: return state.reduction()
        return state.copy(
            pending = state.pending.copy(withdrawingId = row.id, error = null),
        ).reduction(
            ProfileEffectV2.WithdrawPendingPost(
                sourceId = state.sourceId,
                userId = state.userId,
                reviewableId = row.id,
            ),
        )
    }

    fun onPendingPostWithdrawn(
        state: ProfileStateV2,
        reviewableId: String,
    ): ProfileReductionV2 = state.copy(
        pending = state.pending.copy(
            items = state.pending.items.filterNot { it.id == reviewableId },
            withdrawingId = null,
            error = null,
            phase = ProfileSectionPhaseV2.Ready,
        ),
        bannerMessage = "已撤回待审内容",
    ).reduction()

    fun onPendingPostWithdrawFailed(
        state: ProfileStateV2,
        reviewableId: String,
        message: String,
    ): ProfileReductionV2 = state.copy(
        // Keep the row: the server still holds it, so hiding it would be a lie.
        pending = state.pending.copy(
            withdrawingId = null,
            error = message.ifBlank { "撤回失败" },
        ),
    ).reduction()

    // ---- Local stat-chip preference -----------------------------------------------------------

    fun onStatsPrefsLoaded(
        state: ProfileStateV2,
        prefs: ProfileStatsPrefsV2,
    ): ProfileReductionV2 = state.copy(statsPrefs = prefs).reduction()

    /** The sheet's working copy starts from the saved preference, not from the defaults. */
    fun onOpenStatsEditor(state: ProfileStateV2): ProfileReductionV2 {
        if (!state.showsStatsEditor) return state.reduction()
        return state.copy(
            statsEditor = ProfileStatsEditorV2(prefs = state.statsPrefs),
        ).reduction()
    }

    fun onCloseStatsEditor(state: ProfileStateV2): ProfileReductionV2 =
        state.copy(statsEditor = null).reduction()

    fun onToggleStat(state: ProfileStateV2, key: ProfileStatKeyV2): ProfileReductionV2 {
        val editor = state.statsEditor ?: return state.reduction()
        if (editor.saving) return state.reduction()
        return state.copy(
            statsEditor = editor.copy(prefs = editor.prefs.toggle(key), error = null),
        ).reduction()
    }

    fun onResetStats(state: ProfileStateV2): ProfileReductionV2 {
        val editor = state.statsEditor ?: return state.reduction()
        if (editor.saving) return state.reduction()
        return state.copy(
            statsEditor = editor.copy(prefs = ProfileStatsPrefsV2.Default, error = null),
        ).reduction()
    }

    fun onSaveStats(state: ProfileStateV2): ProfileReductionV2 {
        val editor = state.statsEditor ?: return state.reduction()
        if (editor.saving) return state.reduction()
        if (editor.prefs == state.statsPrefs) {
            // Nothing changed: closing is the honest result of pressing save.
            return state.copy(statsEditor = null).reduction()
        }
        return state.copy(
            statsEditor = editor.copy(saving = true, error = null),
        ).reduction(ProfileEffectV2.SaveStatsPrefs(editor.prefs))
    }

    fun onStatsSaved(state: ProfileStateV2, prefs: ProfileStatsPrefsV2): ProfileReductionV2 =
        state.copy(
            statsPrefs = prefs,
            statsEditor = null,
            bannerMessage = "统计项已更新（仅本机显示）",
        ).reduction()

    fun onStatsSaveFailed(state: ProfileStateV2, message: String): ProfileReductionV2 {
        val editor = state.statsEditor ?: return state.reduction()
        return state.copy(
            statsEditor = editor.copy(
                saving = false,
                error = message.ifBlank { "保存统计项失败" },
            ),
        ).reduction()
    }
}
