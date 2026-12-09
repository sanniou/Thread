package ai.saniou.thread.feature.chat

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
import androidx.compose.ui.unit.dp

/** PM mailbox tab: folder tabs, the paged topic list and the compose entry point. */
@Composable
internal fun ChatPrivateMessageTabBody(
    state: ChatListState,
    onEvent: (ChatListEvent) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadSegmentedTabs(
                options = ChatPmFolder.entries.toList(),
                selected = state.pmFolder,
                onSelect = { onEvent(ChatListEvent.SelectPmFolder(it)) },
                label = { it.label },
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "写私信",
                onClick = { onEvent(ChatListEvent.ShowCompose) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text(
                    text = "+",
                    style = ThreadThemeV2.typography.sectionTitle,
                    color = ThreadThemeV2.colors.ink,
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.pmPhase == ChatListPhase.Loading && state.pmItems.isEmpty() ->
                    ChatSkeletonList()

                state.pmPhase == ChatListPhase.Error && state.pmItems.isEmpty() ->
                    ThreadErrorState(
                        title = "加载站内信失败",
                        message = state.activeError,
                        onRetry = { onEvent(ChatListEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                state.pmItems.isEmpty() -> ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = when (state.pmFolder) {
                        ChatPmFolder.Inbox -> "收件箱是空的"
                        ChatPmFolder.Sent -> "还没有已发送的私信"
                        ChatPmFolder.Archive -> "归档是空的"
                    },
                    body = "站内信来自来源服务器的私信邮箱，不是聊天频道。",
                    primaryAction = if (state.pmFolder == ChatPmFolder.Inbox) {
                        {
                            ThreadButton(
                                onClick = { onEvent(ChatListEvent.ShowCompose) },
                                text = "写私信",
                                size = ThreadButtonSize.Compact,
                            )
                        }
                    } else {
                        null
                    },
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = spacing.s5),
                ) {
                    item(key = "chat-pm-header") {
                        ThreadSectionHeader(
                            title = state.pmFolder.label,
                            count = state.pmItems.size.toString(),
                        )
                    }
                    items(state.pmItems, key = { "pm-${it.topicId}" }) { message ->
                        ChatPrivateMessageRow(
                            message = message,
                            folder = state.pmFolder,
                            onEvent = onEvent,
                        )
                    }
                    if (state.pmHasMore) {
                        item(key = "chat-pm-more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.s3),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.pmLoadingMore) {
                                    ThreadSpinner(size = 16.dp)
                                } else {
                                    ThreadButton(
                                        onClick = {
                                            onEvent(ChatListEvent.LoadMorePrivateMessages)
                                        },
                                        text = "加载更多",
                                        variant = ThreadButtonVariant.Secondary,
                                        size = ThreadButtonSize.Compact,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatPrivateMessageRow(
    message: ChatPrivateMessage,
    folder: ChatPmFolder,
    onEvent: (ChatListEvent) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    var menuOpen by remember(message.topicId) { mutableStateOf(false) }

    ThreadListRow(
        title = message.title,
        meta = message.metaLabel.ifBlank { message.excerpt.ifBlank { "私信" } },
        onClick = { onEvent(ChatListEvent.OpenPrivateMessage(message.topicId)) },
        avatarName = message.authorName.ifBlank { message.title },
        avatarSource = message.accent,
        contentDescription = "私信：${message.title}",
        trailing = {
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = listOf(
                    ThreadPopoverEntryV2.Item(
                        label = "打开",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEvent.OpenPrivateMessage(message.topicId))
                        },
                    ),
                    ThreadPopoverEntryV2.Divider,
                    ThreadPopoverEntryV2.Item(
                        label = if (folder == ChatPmFolder.Archive) "移回收件箱" else "归档",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEvent.RequestArchive(message.topicId))
                        },
                    ),
                ),
                anchor = {
                    ThreadIconButton(
                        contentDescription = "私信操作：${message.title}",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) {
                        Text(
                            text = "⋯",
                            style = typography.sectionTitle,
                            color = colors.inkSecondary,
                        )
                    }
                },
            )
        },
    )
}
