package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadErrorState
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
import androidx.compose.ui.text.style.TextOverflow

/**
 * Pinned messages sheet. The rows are the server's `GET /pins` result; opening the sheet marks
 * them read through the store effect, and unpin is a real connector write.
 */
@Composable
internal fun ChatPinsSheet(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "置顶消息",
        onDismiss = { onEvent(ChatConversationEvent.TogglePins) },
        dismissContentDescription = "关闭置顶消息",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.TogglePins) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when {
            state.pinsLoading -> Box(
                Modifier.fillMaxWidth().padding(spacing.s6),
                contentAlignment = Alignment.Center,
            ) { ThreadSpinner() }

            state.pinsError != null -> ThreadErrorState(
                title = "读取置顶消息失败",
                message = state.pinsError,
                onRetry = { onEvent(ChatConversationEvent.ReloadPins) },
            )

            state.pins.isEmpty() -> Text(
                text = "这个频道还没有置顶消息。",
                style = ThreadTheme.typography.uiBody,
                color = colors.inkMuted,
                modifier = Modifier.padding(
                    horizontal = spacing.s6,
                    vertical = spacing.s4,
                ),
            )

            else -> Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s4),
            ) {
                state.pins.forEach { pin ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.s2)
                            .clickable {
                                onEvent(
                                    ChatConversationEvent.JumpToMessage(pin.message.id),
                                )
                                onEvent(ChatConversationEvent.TogglePins)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = pin.excerpt.ifBlank { pin.message.excerpt },
                                style = ThreadTheme.typography.uiBody,
                                color = colors.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = pin.metaLabel,
                                style = ThreadTheme.typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ThreadButton(
                            onClick = {
                                onEvent(ChatConversationEvent.TogglePin(pin.message.id))
                            },
                            text = "取消置顶",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }
                }
            }
        }
    }
}
