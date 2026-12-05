package ai.saniou.thread.v2.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Owns the one in-flight summarisation request for a conversation.
 *
 * A summary is slow (server-side LLM, up to two minutes) and the server rate-limits to six runs
 * per five minutes, so the controller never queues or retries on its own: the reducer refuses a
 * second run while one is in flight and the sheet offers an explicit retry after a failure.
 *
 * Late answers are dropped by generation. Switching the window is refused while a run is in
 * flight (see [onSummarySinceChanged]), so a generation can only go stale when the page is
 * disposed — the guard still matters because the connector call outlives the composable.
 */
internal class ChatSummaryControllerV2(
    private val dependencies: ChatConversationDependenciesV2,
    private val scope: CoroutineScope,
    private val state: () -> ChatConversationStateV2,
    private val dispatch: (ChatConversationEventV2) -> Unit,
) {
    private var job: Job? = null
    private var generation = 0

    fun start(effect: ChatConversationEffectV2.SummarizeChannel) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        if (!dependencies.supportsAiSummary) {
            dispatch(ChatConversationEventV2.SummaryFailed("该来源未启用 AI 总结"))
            return
        }
        job?.cancel()
        generation += 1
        val token = generation
        job = scope.launch {
            dependencies.summarizeChannel(channelId, effect.sinceHours).fold(
                onSuccess = { summary ->
                    if (token != generation) return@launch
                    dispatch(ChatConversationEventV2.SummaryLoaded(summary))
                },
                onFailure = { error ->
                    if (token != generation) return@launch
                    dispatch(
                        ChatConversationEventV2.SummaryFailed(
                            error.message?.takeIf(String::isNotBlank) ?: "总结失败",
                        ),
                    )
                },
            )
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
