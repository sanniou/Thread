package ai.saniou.thread.feature.chat

/**
 * The `discourse-ai` channel-summary windows, in hours.
 *
 * This is the plugin's wire contract, not a UI preference: it accepts exactly these values and
 * rejects everything else, so the selector offers only these and the connector validates again
 * before the request leaves the client.
 */
val CHAT_SUMMARY_SINCE_HOURS: List<Int> = listOf(1, 3, 6, 12, 24, 72, 168)

/** Default window: one day of chat, the reference client's own default. */
const val DEFAULT_SUMMARY_SINCE_HOURS: Int = 24

/**
 * AI-summary transitions.
 *
 * The summary belongs to one `(channel, window)` pair, so switching the window drops the text and
 * any error instead of showing a one-day summary under a one-hour label. A run in flight keeps its
 * window: [onSummarySinceChanged] refuses to switch while [ChatConversationState.summaryRunning]
 * is true, because the connector has no cancellation handle and a late answer for the old window
 * would be indistinguishable from one for the new window.
 */
internal fun onToggleSummary(
    state: ChatConversationState,
): ChatConversationReduction {
    if (!state.aiSummarySupported) return state.reduction()
    if (state.summaryOpen) return state.copy(summaryOpen = false).reduction()
    return state.copy(
        summaryOpen = true,
        threadPanelOpen = false,
        pinsOpen = false,
        membersOpen = false,
        searchOpen = false,
    ).reduction()
}

internal fun onSummarySinceChanged(
    state: ChatConversationState,
    event: ChatConversationEvent.SummarySinceChanged,
): ChatConversationReduction {
    if (event.sinceHours !in CHAT_SUMMARY_SINCE_HOURS) return state.reduction()
    if (event.sinceHours == state.summarySinceHours) return state.reduction()
    if (state.summaryRunning) return state.reduction()
    return state.copy(
        summarySinceHours = event.sinceHours,
        summaryText = null,
        summaryError = null,
    ).reduction()
}

internal fun onGenerateSummary(
    state: ChatConversationState,
): ChatConversationReduction {
    if (!state.aiSummarySupported) return state.reduction()
    if (state.summaryRunning) return state.reduction()
    return state.copy(
        summaryOpen = true,
        summaryRunning = true,
        summaryError = null,
        summaryText = null,
    ).reduction(ChatConversationEffect.SummarizeChannel(state.summarySinceHours))
}

internal fun onSummaryLoaded(
    state: ChatConversationState,
    event: ChatConversationEvent.SummaryLoaded,
): ChatConversationReduction {
    val summary = event.summary.trim()
    if (summary.isEmpty()) {
        // An empty body is not a summary; keep the run honest instead of showing blank space.
        return state.copy(
            summaryRunning = false,
            summaryText = null,
            summaryError = "总结接口没有返回内容",
        ).reduction()
    }
    return state.copy(
        summaryRunning = false,
        summaryText = summary,
        summaryError = null,
    ).reduction()
}

internal fun onSummaryFailed(
    state: ChatConversationState,
    event: ChatConversationEvent.SummaryFailed,
): ChatConversationReduction = state.copy(
    summaryRunning = false,
    summaryText = null,
    summaryError = event.message.ifBlank { "总结失败" },
).reduction()

internal fun onSummaryCopied(
    state: ChatConversationState,
): ChatConversationReduction = state.copy(
    bannerMessage = "已复制总结",
    bannerIsError = false,
).reduction()

internal fun onCopySummary(
    state: ChatConversationState,
): ChatConversationReduction {
    val summary = state.summaryText?.takeIf(String::isNotBlank) ?: return state.reduction()
    return state.reduction(ChatConversationEffect.CopyText(summary, fromSummary = true))
}
