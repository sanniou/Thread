package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun ChatPinsSheetV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "置顶消息",
        onDismiss = { onEvent(ChatConversationEventV2.TogglePins) },
        dismissContentDescription = "关闭置顶消息",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.TogglePins) },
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
                onRetry = { onEvent(ChatConversationEventV2.ReloadPins) },
            )

            state.pins.isEmpty() -> Text(
                text = "这个频道还没有置顶消息。",
                style = ThreadThemeV2.typography.uiBody,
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
                                    ChatConversationEventV2.JumpToMessage(pin.message.id),
                                )
                                onEvent(ChatConversationEventV2.TogglePins)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = pin.excerpt.ifBlank { pin.message.excerpt },
                                style = ThreadThemeV2.typography.uiBody,
                                color = colors.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = pin.metaLabel,
                                style = ThreadThemeV2.typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ThreadButton(
                            onClick = {
                                onEvent(ChatConversationEventV2.TogglePin(pin.message.id))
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
