package ai.saniou.thread.v2.feed

/**
 * Sheet transitions and the two server actions the feed owns outside a row:
 * block-rule editing behind the “已隐藏 N 条” hint, and the bulk dismiss of the
 * new/unread set.
 *
 * Both are write paths, so a failure is reported instead of being swallowed, and both
 * reload the page on success because the rule set / tracking state is what produced the rows.
 */

internal fun onAddBlockKeyword(state: FeedStateV2, keyword: String): FeedReductionV2 {
    val cleaned = keyword.trim()
    if (cleaned.isEmpty()) return state.reduction()
    return state.reduction(FeedEffectV2.AddBlockKeyword(cleaned))
}

internal fun onRemoveBlockRule(state: FeedStateV2, id: Long): FeedReductionV2 =
    state.reduction(FeedEffectV2.RemoveBlockRule(id))

internal fun onBlockRulesUpdated(
    state: FeedStateV2,
    event: FeedEventV2.BlockRulesUpdated,
): FeedReductionV2 {
    if (!event.ok) {
        return state.copy(blockRules = event.rules).reduction(
            FeedEffectV2.Notify("屏蔽规则保存失败"),
        )
    }
    // The rule set decides which rows are hidden, so the visible page must be re-read
    // rather than patched: a new keyword can hide rows that are already loaded.
    val next = state.copy(blockRules = event.rules).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

internal fun onConfirmDismiss(state: FeedStateV2): FeedReductionV2 {
    val sheet = state.sheet as? FeedSheetV2.Dismiss ?: return state.reduction()
    if (state.dismissing) return state.reduction()
    if (state.selectedSource?.supportsDismiss != true) return state.reduction()
    return state.copy(dismissing = true).reduction(FeedEffectV2.Dismiss(sheet.unreadOnly))
}

internal fun onDismissSucceeded(state: FeedStateV2): FeedReductionV2 {
    val next = state.copy(
        sheet = null,
        dismissing = false,
    ).restarting()
    return next.reduction(
        FeedEffectV2.Notify("已清除，正在重新读取"),
        FeedEffectV2.Load(next.query(emptyMap()), append = false),
    )
}
