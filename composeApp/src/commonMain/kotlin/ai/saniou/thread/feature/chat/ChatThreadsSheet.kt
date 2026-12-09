package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val CHAT_THREAD_SHEET_TAG = "chat-thread-sheet"
internal const val CHAT_THREAD_DETAIL_TAG = "chat-thread-detail"

/**
 * Message threads sheet.
 *
 * The list is the server's `GET /chat/api/channels/{id}/threads` result. Opening one row loads
 * that thread's replies from `GET .../threads/{threadId}/messages` and immediately marks it read
 * (`PUT .../threads/{threadId}/read`) — that PUT is the only thread-read contract Discourse
 * exposes; the list payload carries no per-thread read flag, so [ChatThreadDetailState.readIds]
 * only ever contains threads whose PUT succeeded in this session.
 */
@Composable
internal fun ChatThreadsSheet(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val detail = state.threadDetail
    val openThreadId = detail.openThreadId
    if (openThreadId != null) {
        ChatThreadDetailSheet(state = state, onEvent = onEvent)
        return
    }
    ThreadSheetScaffold(
        title = "消息线程",
        subtitle = "回复会带上线程 id 发送；打开线程会向服务器上报已读。",
        onDismiss = { onEvent(ChatConversationEvent.ToggleThreadPanel) },
        dismissContentDescription = "关闭消息线程",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.ToggleThreadPanel) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
        modifier = Modifier.testTag(CHAT_THREAD_SHEET_TAG),
    ) {
        when {
            state.threadsLoading -> Box(
                Modifier.fillMaxWidth().padding(spacing.s6),
                contentAlignment = Alignment.Center,
            ) { ThreadSpinner() }

            state.threadsError != null -> Text(
                text = state.threadsError,
                style = ThreadTheme.typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = spacing.s6, vertical = spacing.s4),
            )

            state.threads.isEmpty() -> Text(
                text = "这个频道还没有线程。",
                style = ThreadTheme.typography.uiBody,
                color = colors.inkMuted,
                modifier = Modifier.padding(
                    horizontal = spacing.s6,
                    vertical = spacing.s4,
                ),
            )

            else -> Column(Modifier.fillMaxWidth()) {
                state.threads.forEach { thread ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.s4, vertical = spacing.s2)
                            .clickable {
                                onEvent(ChatConversationEvent.OpenThread(thread.id))
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = thread.title.ifBlank { "线程 ${thread.id}" },
                                style = ThreadTheme.typography.label,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = thread.metaLabel,
                                style = ThreadTheme.typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (detail.isRead(thread.id)) {
                            ThreadBadge(text = "已读", tone = ThreadBadgeTone.Ok)
                        }
                        ThreadButton(
                            onClick = {
                                onEvent(ChatConversationEvent.OpenThread(thread.id))
                            },
                            text = "查看",
                            variant = ThreadButtonVariant.Secondary,
                            size = ThreadButtonSize.Compact,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatThreadDetailSheet(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val detail = state.threadDetail
    val threadId = detail.openThreadId ?: return
    val thread = state.threads.firstOrNull { it.id == threadId }
    val read = detail.isRead(threadId)
    val pendingRead = detail.readPendingId == threadId
    ThreadSheetScaffold(
        title = thread?.title?.ifBlank { "线程 $threadId" } ?: "线程 $threadId",
        subtitle = if (read) "已标记为已读" else "打开时已请求标记为已读",
        onDismiss = { onEvent(ChatConversationEvent.CloseThread) },
        dismissContentDescription = "返回线程列表",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.CloseThread) },
                text = "返回",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.MarkThreadRead(threadId)) },
                text = "标记已读",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = !pendingRead,
                loading = pendingRead,
            )
        },
        modifier = Modifier.testTag(CHAT_THREAD_DETAIL_TAG),
    ) {
        detail.readError?.let { message ->
            Text(
                text = message,
                style = ThreadTheme.typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
        when {
            detail.loading -> Box(
                Modifier.fillMaxWidth().padding(spacing.s6),
                contentAlignment = Alignment.Center,
            ) { ThreadSpinner() }

            detail.error != null -> Column(
                Modifier.fillMaxWidth().padding(horizontal = spacing.s5, vertical = spacing.s3),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = detail.error,
                    style = ThreadTheme.typography.meta,
                    color = colors.danger,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.OpenThread(threadId)) },
                    text = "重试",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                )
            }

            detail.messages.isEmpty() -> Text(
                text = "这个线程还没有回复。",
                style = ThreadTheme.typography.uiBody,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s6, vertical = spacing.s4),
            )

            else -> Column(Modifier.fillMaxWidth()) {
                detail.messages.forEach { message ->
                    // Thread messages are a read-only context here; acting on one belongs to the
                    // main window, whose optimistic paths this list does not mirror.
                    ChatMessageRow(
                        message = message,
                        replyTarget = null,
                        onEvent = onEvent,
                        interactive = false,
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            horizontalArrangement = Arrangement.End,
        ) {
            ThreadButton(
                onClick = {
                    onEvent(ChatConversationEvent.ReplyInThread(threadId, thread?.title.orEmpty()))
                    onEvent(ChatConversationEvent.ToggleThreadPanel)
                },
                text = "在此线程回复",
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}
