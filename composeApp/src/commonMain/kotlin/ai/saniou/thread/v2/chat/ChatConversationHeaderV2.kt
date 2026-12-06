package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSearchGlyphV2
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun ChatConversationHeaderV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var menuOpen by remember { mutableStateOf(false) }
    val isPhone = ThreadThemeV2.window.isPhone
    val channel = state.channel
    val title = channel?.title ?: "频道 ${state.channelId}"
    val subtitle = channel?.metaLabel?.takeIf { it.isNotBlank() }
        ?: listOf(state.sourceName, "频道 ${state.channelId}")
            .filter { it.isNotBlank() }
            .joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
            .padding(horizontal = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSizeV2.Compact,
                modifier = Modifier.testTag("chat-back"),
            ) {
                Text("‹", style = typography.sectionTitle, color = colors.ink)
            }
        }
        ThreadAvatar(
            name = if (channel?.direct == true) "@" else (channel?.title ?: "#"),
            size = ThreadAvatarSizeV2.Sm,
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
            onClick = { onEvent(ChatConversationEventV2.ToggleSearch) },
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            ThreadSearchGlyphV2()
        }
        if (state.aiSummarySupported) {
            // A labelled action on desktop, a compact glyph where the header is tight.
            if (isPhone) {
                ThreadIconButton(
                    contentDescription = AI_SUMMARY_LABEL,
                    onClick = { onEvent(ChatConversationEventV2.ToggleSummary) },
                    selected = state.summaryOpen,
                    enabled = !state.summaryRunning,
                    loading = state.summaryRunning,
                    size = ThreadIconButtonSizeV2.Compact,
                    modifier = Modifier.testTag(AI_SUMMARY_BUTTON_TAG),
                ) {
                    Text(text = "AI", style = typography.micro, color = colors.inkSecondary)
                }
            } else {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.ToggleSummary) },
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
                onClick = { onEvent(ChatConversationEventV2.ToggleThreadPanel) },
                selected = state.threadPanelOpen,
                size = ThreadIconButtonSizeV2.Compact,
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
                onClick = { onEvent(ChatConversationEventV2.TogglePins) },
                selected = state.pinsOpen,
                size = ThreadIconButtonSizeV2.Compact,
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
                onClick = { onEvent(ChatConversationEventV2.ToggleMembers) },
                selected = state.membersOpen,
                size = ThreadIconButtonSizeV2.Compact,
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
                        ThreadPopoverEntryV2.Item(
                            label = "消息线程",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEventV2.ToggleThreadPanel)
                            },
                        ),
                    )
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "置顶消息",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEventV2.TogglePins)
                            },
                        ),
                    )
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "频道成员",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEventV2.ToggleMembers)
                            },
                        ),
                    )
                    add(ThreadPopoverEntryV2.Divider)
                }
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "跳到上次阅读",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatConversationEventV2.JumpToLastRead)
                        },
                    ),
                )
                if (state.aiSummarySupported) {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "AI 总结",
                            onClick = {
                                menuOpen = false
                                onEvent(ChatConversationEventV2.ToggleSummary)
                            },
                        ),
                    )
                }
                add(ThreadPopoverEntryV2.Divider)
                ChatNotificationLevelV2.entries.forEach { level ->
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "通知：${level.label}",
                            enabled = level != state.notificationLevel,
                            onClick = {
                                menuOpen = false
                                onEvent(
                                    ChatConversationEventV2.SetNotificationLevel(level),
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
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("⋯", style = typography.sectionTitle, color = colors.inkSecondary)
                }
            },
        )
    }
}

