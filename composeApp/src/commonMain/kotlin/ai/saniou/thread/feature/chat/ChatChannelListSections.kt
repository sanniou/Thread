package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** Channel/DM tab body: local filter, browse entry and the joined-channel rows. */
@Composable
internal fun ChatChannelTabBody(
    state: ChatListState,
    onEvent: (ChatListEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    if (state.browseOpen) {
        ChatBrowsePanel(state = state, onEvent = onEvent)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadSearchField(
                value = state.query,
                onValueChange = { onEvent(ChatListEvent.QueryChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = if (state.tab == ChatListTab.DirectMessages) {
                    "搜索私信会话"
                } else {
                    "搜索已加入的频道"
                },
                onSearch = { onEvent(ChatListEvent.SearchSubmitted) },
                clearContentDescription = "清除搜索",
            )
            if (state.tab == ChatListTab.Channels) {
                ThreadChip(
                    label = "浏览",
                    onClick = { onEvent(ChatListEvent.ToggleBrowse) },
                    leadingIcon = {
                        Text(
                            text = "+",
                            style = ThreadTheme.typography.sectionTitle,
                            color = ThreadTheme.colors.inkSecondary,
                        )
                    },
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> ChatSkeletonList()
                state.phase == ChatListPhase.Error && state.channels.isEmpty() ->
                    ThreadErrorState(
                        title = "加载聊天频道失败",
                        message = state.activeError,
                        onRetry = { onEvent(ChatListEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                state.visibleChannels.isEmpty() -> ChatChannelEmpty(state, onEvent)
                else -> ChatChannelList(state, onEvent)
            }
        }
    }
}

@Composable
private fun ChatChannelList(
    state: ChatListState,
    onEvent: (ChatListEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        item(key = "chat-channel-header") {
            ThreadSectionHeader(
                title = if (state.tab == ChatListTab.DirectMessages) {
                    "私信会话"
                } else {
                    "频道"
                },
                count = state.visibleChannels.size.toString(),
            )
        }
        items(state.visibleChannels, key = { it.id }) { channel ->
            ChatChannelRow(
                channel = channel,
                leaving = channel.id in state.leavingIds,
                onEvent = onEvent,
            )
        }
        item(key = "chat-channel-filter-note") {
            if (state.isFiltering) {
                Text(
                    text = "本地筛选已加入的频道；要搜索来源服务器，请使用「浏览」。",
                    style = ThreadTheme.typography.micro,
                    color = ThreadTheme.colors.inkMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s5, vertical = spacing.s2),
                )
            }
        }
    }
}

@Composable
private fun ChatChannelRow(
    channel: ChatChannel,
    leaving: Boolean,
    onEvent: (ChatListEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    var menuOpen by remember(channel.id) { mutableStateOf(false) }

    ThreadListRow(
        title = if (channel.direct) "@${channel.title}" else channel.title,
        meta = channel.metaLabel.ifBlank { "还没有消息" },
        onClick = { onEvent(ChatListEvent.OpenChannel(channel.id)) },
        avatarName = channel.title,
        unread = channel.hasUnread,
        badges = {
            if (channel.muted) {
                ThreadBadge(text = "已静音", tone = ThreadBadgeTone.Neutral)
            }
            if (channel.starred) {
                ThreadBadge(text = "★", tone = ThreadBadgeTone.Warn)
            }
            if (channel.mentionCount > 0) {
                ThreadBadge(
                    text = "${channel.mentionCount} 提及",
                    tone = ThreadBadgeTone.Accent,
                )
            } else if (channel.unreadCount > 0) {
                ThreadBadge(
                    text = channel.unreadCount.toString(),
                    tone = ThreadBadgeTone.Accent,
                )
            }
        },
        trailing = {
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = listOf(
                    ThreadPopoverEntry.Item(
                        label = "打开会话",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEvent.OpenChannel(channel.id))
                        },
                    ),
                    ThreadPopoverEntry.Divider,
                    ThreadPopoverEntry.Item(
                        label = "退出频道",
                        destructive = true,
                        enabled = !leaving,
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEvent.LeaveChannel(channel.id))
                        },
                    ),
                ),
                anchor = {
                    ThreadIconButton(
                        contentDescription = "频道操作：${channel.title}",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSize.Compact,
                    ) {
                        Text("⋯", style = typography.sectionTitle, color = colors.inkSecondary)
                    }
                },
            )
        },
    )
}

@Composable
private fun ChatChannelEmpty(
    state: ChatListState,
    onEvent: (ChatListEvent) -> Unit,
) {
    val reason = state.emptyReason() ?: ThreadEmptyReason.NoContent
    val direct = state.tab == ChatListTab.DirectMessages
    ThreadEmptyState(
        reason = reason,
        title = when {
            state.isFiltering -> "没有匹配的${if (direct) "私信" else "频道"}"
            direct -> "还没有私信会话"
            else -> "还没有加入频道"
        },
        body = when {
            state.isFiltering -> "筛选只作用于已加载的频道；清除关键词后可查看全部。"
            direct -> "收到或发起私信后，会话会出现在这里。"
            else -> "加入来源中的公开频道后，消息会出现在这里。"
        },
        primaryAction = if (!direct) {
            {
                ThreadButton(
                    onClick = { onEvent(ChatListEvent.ToggleBrowse) },
                    text = "浏览频道",
                    size = ThreadButtonSize.Compact,
                )
            }
        } else {
            null
        },
        secondaryAction = if (state.isFiltering) {
            {
                ThreadButton(
                    onClick = { onEvent(ChatListEvent.ClearQuery) },
                    text = "清除关键词",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        } else {
            null
        },
    )
}

@Composable
internal fun ChatSkeletonList() {
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = ThreadTheme.spacing.s3),
    ) {
        repeat(5) {
            ThreadSkeletonRow(
                modifier = Modifier.padding(horizontal = ThreadTheme.spacing.s5),
            )
        }
    }
}
