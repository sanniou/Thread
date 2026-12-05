package ai.saniou.thread.v2.chat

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
 * window: [onSummarySinceChanged] refuses to switch while [ChatConversationStateV2.summaryRunning]
 * is true, because the connector has no cancellation handle and a late answer for the old window
 * would be indistinguishable from one for the new window.
 */
internal fun onToggleSummary(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.SummarySinceChanged,
): ChatConversationReductionV2 {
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
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    if (!state.aiSummarySupported) return state.reduction()
    if (state.summaryRunning) return state.reduction()
    return state.copy(
        summaryOpen = true,
        summaryRunning = true,
        summaryError = null,
        summaryText = null,
    ).reduction(ChatConversationEffectV2.SummarizeChannel(state.summarySinceHours))
}

internal fun onSummaryLoaded(
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.SummaryLoaded,
): ChatConversationReductionV2 {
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
    state: ChatConversationStateV2,
    event: ChatConversationEventV2.SummaryFailed,
): ChatConversationReductionV2 = state.copy(
    summaryRunning = false,
    summaryText = null,
    summaryError = event.message.ifBlank { "总结失败" },
).reduction()

internal fun onSummaryCopied(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 = state.copy(
    bannerMessage = "已复制总结",
    bannerIsError = false,
).reduction()

internal fun onCopySummary(
    state: ChatConversationStateV2,
): ChatConversationReductionV2 {
    val summary = state.summaryText?.takeIf(String::isNotBlank) ?: return state.reduction()
    return state.reduction(ChatConversationEffectV2.CopyText(summary, fromSummary = true))
}
