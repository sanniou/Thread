package ai.saniou.thread.feature.feed

/**
 * Sheet transitions and the two server actions the feed owns outside a row:
 * block-rule editing behind the “已隐藏 N 条” hint, and the bulk dismiss of the
 * new/unread set.
 *
 * Both are write paths, so a failure is reported instead of being swallowed, and both
 * reload the page on success because the rule set / tracking state is what produced the rows.
 */

internal fun onAddBlockKeyword(state: FeedState, keyword: String): FeedReduction {
    val cleaned = keyword.trim()
    if (cleaned.isEmpty()) return state.reduction()
    return state.reduction(FeedEffect.AddBlockKeyword(cleaned))
}

internal fun onRemoveBlockRule(state: FeedState, id: Long): FeedReduction =
    state.reduction(FeedEffect.RemoveBlockRule(id))

internal fun onBlockRulesUpdated(
    state: FeedState,
    event: FeedEvent.BlockRulesUpdated,
): FeedReduction {
    if (!event.ok) {
        return state.copy(blockRules = event.rules).reduction(
            FeedEffect.Notify("屏蔽规则保存失败"),
        )
    }
    // The rule set decides which rows are hidden, so the visible page must be re-read
    // rather than patched: a new keyword can hide rows that are already loaded.
    val next = state.copy(blockRules = event.rules).restarting()
    return next.reduction(FeedEffect.Load(next.query(emptyMap()), append = false))
}

internal fun onConfirmDismiss(state: FeedState): FeedReduction {
    val sheet = state.sheet as? FeedSheet.Dismiss ?: return state.reduction()
    if (state.dismissing) return state.reduction()
    if (state.selectedSource?.supportsDismiss != true) return state.reduction()
    return state.copy(dismissing = true).reduction(FeedEffect.Dismiss(sheet.unreadOnly))
}

internal fun onDismissSucceeded(state: FeedState): FeedReduction {
    val next = state.copy(
        sheet = null,
        dismissing = false,
    ).restarting()
    return next.reduction(
        FeedEffect.Notify("已清除，正在重新读取"),
        FeedEffect.Load(next.query(emptyMap()), append = false),
    )
}
