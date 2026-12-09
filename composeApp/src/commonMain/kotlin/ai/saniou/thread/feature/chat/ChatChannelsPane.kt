package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

internal const val CHAT_CHANNELS_PAGE_TAG = "thread-chat-channels-page"

/**
 * T2 / Chat destination list. Channels, direct-message conversations and the
 * private-message mailbox share one page: the tab strip decides which of the
 * three connector reads is shown, and the browse panel is the only server-side
 * channel search.
 *
 * Stateless: [state] comes from [ChatListStore], every interaction is a
 * [ChatListEvent]. The shell keeps its list header, so this page starts with
 * the tab strip instead of a second title.
 */
@Composable
fun ChatChannelsPane(
    state: ChatListState,
    onEvent: (ChatListEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val tabs = if (state.privateMessagesSupported) {
        ChatListTab.entries.toList()
    } else {
        listOf(ChatListTab.Channels, ChatListTab.DirectMessages)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(CHAT_CHANNELS_PAGE_TAG)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) {
                    return@onPreviewKeyEvent false
                }
                when {
                    state.pendingLeaveId != null -> {
                        onEvent(ChatListEvent.CancelLeave)
                        true
                    }

                    state.pendingArchiveId != null -> {
                        onEvent(ChatListEvent.CancelArchive)
                        true
                    }

                    state.newChat != null -> {
                        onEvent(ChatListEvent.DismissNewChat)
                        true
                    }

                    state.pmCompose != null -> {
                        onEvent(ChatListEvent.DismissCompose)
                        true
                    }

                    state.browseOpen -> {
                        onEvent(ChatListEvent.DismissBrowse)
                        true
                    }

                    state.query.isNotBlank() -> {
                        onEvent(ChatListEvent.ClearQuery)
                        true
                    }

                    else -> false
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadSegmentedTabs(
                options = tabs,
                selected = state.tab,
                onSelect = { onEvent(ChatListEvent.SelectTab(it)) },
                label = { tab ->
                    val count = state.countFor(tab)
                    if (count > 0) "${tab.label} $count" else tab.label
                },
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "新建会话",
                onClick = { onEvent(ChatListEvent.ShowNewChat) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("✎", style = ThreadTheme.typography.sectionTitle)
            }
            ThreadIconButton(
                contentDescription = "刷新聊天列表",
                onClick = { onEvent(ChatListEvent.Refresh) },
                loading = state.refreshing,
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("↻", style = ThreadTheme.typography.sectionTitle)
            }
        }
        state.bannerMessage?.let { message ->
            ChatInlineBanner(
                message = message,
                isError = state.bannerIsError,
                onDismiss = { onEvent(ChatListEvent.DismissBanner) },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.tab) {
                ChatListTab.Channels,
                ChatListTab.DirectMessages,
                -> ChatChannelTabBody(state = state, onEvent = onEvent)

                ChatListTab.PrivateMessages ->
                    ChatPrivateMessageTabBody(state = state, onEvent = onEvent)
            }
        }
    }

    state.newChat?.let { dialog ->
        ChatNewChatSheet(
            dialog = dialog,
            creating = state.creatingChat,
            onEvent = onEvent,
        )
    }
    state.pmCompose?.let { dialog ->
        ChatComposePrivateMessageSheet(
            dialog = dialog,
            onEvent = onEvent,
        )
    }
    state.pendingLeaveChannel?.let { channel ->
        ThreadSheetScaffold(
            title = "退出频道？",
            subtitle = channel.title,
            onDismiss = { onEvent(ChatListEvent.CancelLeave) },
            dismissContentDescription = "取消退出",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatListEvent.CancelLeave) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatListEvent.ConfirmLeave) },
                    text = if (channel.id in state.leavingIds) "正在退出" else "退出",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                    loading = channel.id in state.leavingIds,
                )
            },
        ) {
            Text(
                text = "退出后该频道会从聊天列表移除；消息记录仍保留在来源服务器上。",
                style = ThreadTheme.typography.uiBody,
                color = colors.inkSecondary,
                modifier = Modifier.padding(
                    horizontal = spacing.s6,
                    vertical = spacing.s4,
                ),
            )
        }
    }
    state.pendingArchiveMessage?.let { message ->
        val archiving = state.archiving
        val inArchive = state.pmFolder == ChatPmFolder.Archive
        ThreadSheetScaffold(
            title = if (inArchive) "移回收件箱？" else "归档私信？",
            subtitle = message.title,
            onDismiss = { if (!archiving) onEvent(ChatListEvent.CancelArchive) },
            dismissContentDescription = "取消归档",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatListEvent.CancelArchive) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !archiving,
                )
                ThreadButton(
                    onClick = { onEvent(ChatListEvent.ConfirmArchive) },
                    text = if (inArchive) "移回" else "归档",
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Compact,
                    loading = archiving,
                )
            },
        ) {
            Text(
                text = if (inArchive) {
                    "该私信会回到收件箱，仍然可以在站内信列表中打开。"
                } else {
                    "该私信会移动到归档，不会删除内容。"
                },
                style = ThreadTheme.typography.uiBody,
                color = colors.inkSecondary,
                modifier = Modifier.padding(
                    horizontal = spacing.s6,
                    vertical = spacing.s4,
                ),
            )
        }
    }
}

@Composable
private fun ChatInlineBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s1)
            .background(
                color = if (isError) colors.dangerSoft else colors.accentSoft,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(
                    ThreadTheme.radii.md,
                ),
            )
            .padding(start = spacing.s3, end = spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = message,
            style = ThreadTheme.typography.meta,
            color = if (isError) colors.danger else colors.onAccentSoft,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = spacing.s2),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("×", style = ThreadTheme.typography.sectionTitle)
        }
    }
}
