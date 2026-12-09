package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSearchGlyph
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ChatConversationHeader(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var menuOpen by remember { mutableStateOf(false) }
    val isPhone = ThreadTheme.window.isPhone
    val channel = state.channel
    val title = channel?.title ?: "频道 ${state.channelId}"
    val subtitle = channel?.metaLabel?.takeIf { it.isNotBlank() }
        ?: listOf(state.sourceName, "频道 ${state.channelId}")
            .filter { it.isNotBlank() }
            .joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.headerHeight)
            .padding(horizontal = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSize.Compact,
                modifier = Modifier.testTag("chat-back"),
            ) {
                Text("‹", style = typography.sectionTitle, color = colors.ink)
            }
        }
        ThreadAvatar(
            name = if (channel?.direct == true) "@" else (channel?.title ?: "#"),
            size = ThreadAvatarSize.Sm,
            source = state.accent,
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = title,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.isMuted) {
                    ThreadBadge(text = "已静音", tone = ThreadBadgeTone.Neutral)
                }
            }
            Text(
                text = subtitle,
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadIconButton(
            contentDescription = "搜索频道消息",
            onClick = { onEvent(ChatConversationEvent.ToggleSearch) },
            size = ThreadIconButtonSize.Compact,
        ) {
            ThreadSearchGlyph()
        }
        if (state.aiSummarySupported) {
            // A labelled action on desktop, a compact glyph where the header is tight.
            if (isPhone) {
                ThreadIconButton(
                    contentDescription = AI_SUMMARY_LABEL,
                    onClick = { onEvent(ChatConversationEvent.ToggleSummary) },
                    selected = state.summaryOpen,
                    enabled = !state.summaryRunning,
                    loading = state.summaryRunning,
                    size = ThreadIconButtonSize.Compact,
                    modifier = Modifier.testTag(AI_SUMMARY_BUTTON_TAG),
                ) {
                    Text(text = "AI", style = typography.micro, color = colors.inkSecondary)
                }
            } else {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.ToggleSummary) },
                    text = AI_SUMMARY_LABEL,
                    variant = if (state.summaryOpen) {
                        ThreadButtonVariant.Secondary
                    } else {
                        ThreadButtonVariant.Quiet
                    },
                    size = ThreadButtonSize.Compact,
                    enabled = !state.summaryRunning,
                    loading = state.summaryRunning,
                    contentDescription = AI_SUMMARY_LABEL,
                    modifier = Modifier.testTag(AI_SUMMARY_BUTTON_TAG),
                )
            }
        }
        if (!isPhone) {
            ThreadIconButton(
                contentDescription = "消息线程",
                onClick = { onEvent(ChatConversationEvent.ToggleThreadPanel) },
                selected = state.threadPanelOpen,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Forum,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            ThreadIconButton(
                contentDescription = "置顶消息",
                onClick = { onEvent(ChatConversationEvent.TogglePins) },
                selected = state.pinsOpen,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(
                    imageVector = Icons.Outlined.PushPin,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            ThreadIconButton(
                contentDescription = "频道成员",
                onClick = { onEvent(ChatConversationEvent.ToggleMembers) },
                selected = state.membersOpen,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(
                    imageVector = Icons.Outlined.People,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        ThreadPopoverMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            items = buildList {
                if (isPhone) {
                    add(
                        ThreadPopoverEntry.Item(
                            label = "消息线程",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEvent.ToggleThreadPanel)
                            },
                        ),
                    )
                    add(
                        ThreadPopoverEntry.Item(
                            label = "置顶消息",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEvent.TogglePins)
                            },
                        ),
                    )
                    add(
                        ThreadPopoverEntry.Item(
                            label = "频道成员",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEvent.ToggleMembers)
                            },
                        ),
                    )
                    add(ThreadPopoverEntry.Divider)
                }
                add(
                    ThreadPopoverEntry.Item(
                        label = "跳到上次阅读",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatConversationEvent.JumpToLastRead)
                        },
                    ),
                )
                if (state.aiSummarySupported) {
                    add(
                        ThreadPopoverEntry.Item(
                            label = "AI 总结",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEvent.ToggleSummary)
                            },
                        ),
                    )
                }
                add(ThreadPopoverEntry.Divider)
                ChatNotificationLevel.entries.forEach { level ->
                    add(
                        ThreadPopoverEntry.Item(
                            label = "通知：${level.label}",
                            enabled = level != state.notificationLevel,
                            onClick = {
                                menuOpen = false
                                onEvent(
                                    ChatConversationEvent.SetNotificationLevel(level),
                                )
                            },
                        ),
                    )
                }
            },
            anchor = {
                ThreadIconButton(
                    contentDescription = "会话操作",
                    onClick = { menuOpen = true },
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Text("⋯", style = typography.sectionTitle, color = colors.inkSecondary)
                }
            },
        )
    }
}

