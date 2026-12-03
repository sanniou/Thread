package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val CHAT_CHANNELS_PAGE_TAG = "v2-chat-channels-page"

/**
 * T2 / Chat destination list. Channels, direct-message conversations and the
 * private-message mailbox share one page: the tab strip decides which of the
 * three connector reads is shown, and the browse panel is the only server-side
 * channel search.
 *
 * Stateless: [state] comes from [ChatListStoreV2], every interaction is a
 * [ChatListEventV2]. The shell keeps its list header, so this page starts with
 * the tab strip instead of a second title.
 */
@Composable
fun ChatChannelsPaneV2(
    state: ChatListStateV2,
    onEvent: (ChatListEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val tabs = if (state.privateMessagesSupported) {
        ChatListTabV2.entries.toList()
    } else {
        listOf(ChatListTabV2.Channels, ChatListTabV2.DirectMessages)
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
                        onEvent(ChatListEventV2.CancelLeave)
                        true
                    }

                    state.pendingArchiveId != null -> {
                        onEvent(ChatListEventV2.CancelArchive)
                        true
                    }

                    state.pmCompose != null -> {
                        onEvent(ChatListEventV2.DismissCompose)
                        true
                    }

                    state.browseOpen -> {
                        onEvent(ChatListEventV2.DismissBrowse)
                        true
                    }

                    state.query.isNotBlank() -> {
                        onEvent(ChatListEventV2.ClearQuery)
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
                onSelect = { onEvent(ChatListEventV2.SelectTab(it)) },
                label = { tab ->
                    val count = state.countFor(tab)
                    if (count > 0) "${tab.label} $count" else tab.label
                },
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "刷新聊天列表",
                onClick = { onEvent(ChatListEventV2.Refresh) },
                loading = state.refreshing,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("↻", style = ThreadThemeV2.typography.sectionTitle)
            }
        }
        state.bannerMessage?.let { message ->
            ChatInlineBannerV2(
                message = message,
                isError = state.bannerIsError,
                onDismiss = { onEvent(ChatListEventV2.DismissBanner) },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.tab) {
                ChatListTabV2.Channels,
                ChatListTabV2.DirectMessages,
                -> ChatChannelTabBodyV2(state = state, onEvent = onEvent)

                ChatListTabV2.PrivateMessages ->
                    ChatPrivateMessageTabBodyV2(state = state, onEvent = onEvent)
            }
        }
    }

    state.pmCompose?.let { dialog ->
        ChatComposePrivateMessageSheetV2(
            dialog = dialog,
            onEvent = onEvent,
        )
    }
    state.pendingLeaveChannel?.let { channel ->
        ThreadSheetScaffold(
            title = "退出频道？",
            subtitle = channel.title,
            onDismiss = { onEvent(ChatListEventV2.CancelLeave) },
            dismissContentDescription = "取消退出",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatListEventV2.CancelLeave) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatListEventV2.ConfirmLeave) },
                    text = if (channel.id in state.leavingIds) "正在退出" else "退出",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                    loading = channel.id in state.leavingIds,
                )
            },
        ) {
            Text(
                text = "退出后该频道会从聊天列表移除；消息记录仍保留在来源服务器上。",
                style = ThreadThemeV2.typography.uiBody,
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
        val inArchive = state.pmFolder == ChatPmFolderV2.Archive
        ThreadSheetScaffold(
            title = if (inArchive) "移回收件箱？" else "归档私信？",
            subtitle = message.title,
            onDismiss = { if (!archiving) onEvent(ChatListEventV2.CancelArchive) },
            dismissContentDescription = "取消归档",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatListEventV2.CancelArchive) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !archiving,
                )
                ThreadButton(
                    onClick = { onEvent(ChatListEventV2.ConfirmArchive) },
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
                style = ThreadThemeV2.typography.uiBody,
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
private fun ChatChannelTabBodyV2(
    state: ChatListStateV2,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    if (state.browseOpen) {
        ChatBrowsePanelV2(state = state, onEvent = onEvent)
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
                onValueChange = { onEvent(ChatListEventV2.QueryChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = if (state.tab == ChatListTabV2.DirectMessages) {
                    "搜索私信会话"
                } else {
                    "搜索已加入的频道"
                },
                onSearch = { onEvent(ChatListEventV2.SearchSubmitted) },
                clearContentDescription = "清除搜索",
            )
            if (state.tab == ChatListTabV2.Channels) {
                ThreadChip(
                    label = "浏览",
                    onClick = { onEvent(ChatListEventV2.ToggleBrowse) },
                    leadingIcon = {
                        Text(
                            text = "+",
                            style = ThreadThemeV2.typography.sectionTitle,
                            color = ThreadThemeV2.colors.inkSecondary,
                        )
                    },
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> ChatSkeletonListV2()
                state.phase == ChatListPhaseV2.Error && state.channels.isEmpty() ->
                    ThreadErrorState(
                        title = "加载聊天频道失败",
                        message = state.activeError,
                        onRetry = { onEvent(ChatListEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                state.visibleChannels.isEmpty() -> ChatChannelEmptyV2(state, onEvent)
                else -> ChatChannelListV2(state, onEvent)
            }
        }
    }
}

@Composable
private fun ChatChannelListV2(
    state: ChatListStateV2,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        item(key = "chat-channel-header") {
            ThreadSectionHeader(
                title = if (state.tab == ChatListTabV2.DirectMessages) {
                    "私信会话"
                } else {
                    "频道"
                },
                count = state.visibleChannels.size.toString(),
            )
        }
        items(state.visibleChannels, key = { it.id }) { channel ->
            ChatChannelRowV2(
                channel = channel,
                leaving = channel.id in state.leavingIds,
                onEvent = onEvent,
            )
        }
        item(key = "chat-channel-filter-note") {
            if (state.isFiltering) {
                Text(
                    text = "本地筛选已加入的频道；要搜索来源服务器，请使用「浏览」。",
                    style = ThreadThemeV2.typography.micro,
                    color = ThreadThemeV2.colors.inkMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s5, vertical = spacing.s2),
                )
            }
        }
    }
}

@Composable
private fun ChatChannelRowV2(
    channel: ChatChannelV2,
    leaving: Boolean,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    var menuOpen by remember(channel.id) { mutableStateOf(false) }

    ThreadListRow(
        title = if (channel.direct) "@${channel.title}" else channel.title,
        meta = channel.metaLabel.ifBlank { "还没有消息" },
        onClick = { onEvent(ChatListEventV2.OpenChannel(channel.id)) },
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
                    ThreadPopoverEntryV2.Item(
                        label = "打开会话",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEventV2.OpenChannel(channel.id))
                        },
                    ),
                    ThreadPopoverEntryV2.Divider,
                    ThreadPopoverEntryV2.Item(
                        label = "退出频道",
                        destructive = true,
                        enabled = !leaving,
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEventV2.LeaveChannel(channel.id))
                        },
                    ),
                ),
                anchor = {
                    ThreadIconButton(
                        contentDescription = "频道操作：${channel.title}",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) {
                        Text("⋯", style = typography.sectionTitle, color = colors.inkSecondary)
                    }
                },
            )
        },
    )
}

@Composable
private fun ChatBrowsePanelV2(
    state: ChatListStateV2,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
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
                onValueChange = { onEvent(ChatListEventV2.QueryChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "搜索来源中的公开频道",
                onSearch = { onEvent(ChatListEventV2.SearchSubmitted) },
                loading = state.browseLoading,
                clearContentDescription = "清除搜索",
            )
            ThreadIconButton(
                contentDescription = "关闭频道浏览",
                onClick = { onEvent(ChatListEventV2.DismissBrowse) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("×", style = ThreadThemeV2.typography.sectionTitle)
            }
        }
        Text(
            text = state.browseError
                ?: "输入关键词后按 Enter 搜索来源服务器；清空后按 Enter 浏览全部公开频道。",
            style = ThreadThemeV2.typography.micro,
            color = if (state.browseError != null) colors.danger else colors.inkMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s1),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.browseLoading -> ChatSkeletonListV2()
                state.browseError != null -> ThreadErrorState(
                    title = "浏览频道失败",
                    message = state.browseError,
                    onRetry = { onEvent(ChatListEventV2.SearchSubmitted) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.browseResults.isEmpty() -> ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "没有可加入的频道",
                    body = "来源没有返回公开频道；换个关键词再试。",
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = spacing.s5),
                ) {
                    item(key = "chat-browse-header") {
                        ThreadSectionHeader(
                            title = "公开频道",
                            count = state.browseResults.size.toString(),
                        )
                    }
                    items(state.browseResults, key = { "browse-${it.id}" }) { channel ->
                        val joined = channel.id in state.loadedChannelIds
                        val joining = channel.id in state.joiningIds
                        ThreadListRow(
                            title = channel.title,
                            meta = channel.metaLabel.ifBlank { "公开频道" },
                            onClick = {
                                if (joined) {
                                    onEvent(ChatListEventV2.OpenChannel(channel.id))
                                } else if (!joining) {
                                    onEvent(ChatListEventV2.JoinChannel(channel.id))
                                }
                            },
                            avatarName = channel.title,
                            badges = {
                                if (channel.muted) {
                                    ThreadBadge(text = "已静音", tone = ThreadBadgeTone.Neutral)
                                }
                            },
                            trailing = {
                                if (joined) {
                                    ThreadBadge(text = "已加入", tone = ThreadBadgeTone.Ok)
                                } else {
                                    ThreadButton(
                                        onClick = {
                                            onEvent(ChatListEventV2.JoinChannel(channel.id))
                                        },
                                        text = if (joining) "加入中" else "加入",
                                        variant = ThreadButtonVariant.Secondary,
                                        size = ThreadButtonSize.Compact,
                                        loading = joining,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatPrivateMessageTabBodyV2(
    state: ChatListStateV2,
    onEvent: (ChatListEventV2) -> Unit,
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
                options = ChatPmFolderV2.entries.toList(),
                selected = state.pmFolder,
                onSelect = { onEvent(ChatListEventV2.SelectPmFolder(it)) },
                label = { it.label },
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "写私信",
                onClick = { onEvent(ChatListEventV2.ShowCompose) },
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
                state.pmPhase == ChatListPhaseV2.Loading && state.pmItems.isEmpty() ->
                    ChatSkeletonListV2()

                state.pmPhase == ChatListPhaseV2.Error && state.pmItems.isEmpty() ->
                    ThreadErrorState(
                        title = "加载站内信失败",
                        message = state.activeError,
                        onRetry = { onEvent(ChatListEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                state.pmItems.isEmpty() -> ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = when (state.pmFolder) {
                        ChatPmFolderV2.Inbox -> "收件箱是空的"
                        ChatPmFolderV2.Sent -> "还没有已发送的私信"
                        ChatPmFolderV2.Archive -> "归档是空的"
                    },
                    body = "站内信来自来源服务器的私信邮箱，不是聊天频道。",
                    primaryAction = if (state.pmFolder == ChatPmFolderV2.Inbox) {
                        {
                            ThreadButton(
                                onClick = { onEvent(ChatListEventV2.ShowCompose) },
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
                        ChatPrivateMessageRowV2(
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
                                            onEvent(ChatListEventV2.LoadMorePrivateMessages)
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
private fun ChatPrivateMessageRowV2(
    message: ChatPrivateMessageV2,
    folder: ChatPmFolderV2,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    var menuOpen by remember(message.topicId) { mutableStateOf(false) }

    ThreadListRow(
        title = message.title,
        meta = message.metaLabel.ifBlank { message.excerpt.ifBlank { "私信" } },
        onClick = { onEvent(ChatListEventV2.OpenPrivateMessage(message.topicId)) },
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
                            onEvent(ChatListEventV2.OpenPrivateMessage(message.topicId))
                        },
                    ),
                    ThreadPopoverEntryV2.Divider,
                    ThreadPopoverEntryV2.Item(
                        label = if (folder == ChatPmFolderV2.Archive) "移回收件箱" else "归档",
                        onClick = {
                            menuOpen = false
                            onEvent(ChatListEventV2.RequestArchive(message.topicId))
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

@Composable
private fun ChatChannelEmptyV2(
    state: ChatListStateV2,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val reason = state.emptyReason() ?: ThreadEmptyReasonV2.NoContent
    val direct = state.tab == ChatListTabV2.DirectMessages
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
                    onClick = { onEvent(ChatListEventV2.ToggleBrowse) },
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
                    onClick = { onEvent(ChatListEventV2.ClearQuery) },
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
private fun ChatComposePrivateMessageSheetV2(
    dialog: ChatComposeDialogV2,
    onEvent: (ChatListEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "写私信",
        subtitle = "收件人会收到一条 Discourse 私信主题",
        onDismiss = { onEvent(ChatListEventV2.DismissCompose) },
        dismissContentDescription = "取消写私信",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatListEventV2.DismissCompose) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !dialog.saving,
            )
            ThreadButton(
                onClick = { onEvent(ChatListEventV2.SubmitCompose) },
                text = "发送",
                size = ThreadButtonSize.Compact,
                enabled = dialog.canSubmit,
                loading = dialog.saving,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s6, vertical = spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadTextField(
                value = dialog.recipients,
                onValueChange = { onEvent(ChatListEventV2.ComposeRecipientsChanged(it)) },
                label = "收件人",
                placeholder = "用户名，多个用逗号分隔",
                helper = "示例：alice, bob",
                enabled = !dialog.saving,
                contentDescription = "私信收件人",
            )
            ThreadTextField(
                value = dialog.title,
                onValueChange = { onEvent(ChatListEventV2.ComposeTitleChanged(it)) },
                label = "标题",
                placeholder = "私信主题",
                enabled = !dialog.saving,
                contentDescription = "私信标题",
            )
            ThreadTextField(
                value = dialog.body,
                onValueChange = { onEvent(ChatListEventV2.ComposeBodyChanged(it)) },
                label = "内容",
                placeholder = "写点什么…",
                appearance = ThreadTextFieldAppearanceV2.Composer,
                singleLine = false,
                enabled = !dialog.saving,
                error = dialog.error,
                contentDescription = "私信内容",
                fieldModifier = Modifier.heightIn(min = 120.dp, max = 240.dp),
            )
        }
    }
}

@Composable
private fun ChatInlineBannerV2(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s1)
            .background(
                color = if (isError) colors.dangerSoft else colors.accentSoft,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(
                    ThreadThemeV2.radii.sm,
                ),
            )
            .padding(start = spacing.s3, end = spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = message,
            style = ThreadThemeV2.typography.meta,
            color = if (isError) colors.danger else colors.onAccentSoft,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = spacing.s2),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = ThreadThemeV2.typography.sectionTitle)
        }
    }
}

@Composable
private fun ChatSkeletonListV2() {
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = ThreadThemeV2.spacing.s3),
    ) {
        repeat(5) {
            ThreadSkeletonRow(
                modifier = Modifier.padding(horizontal = ThreadThemeV2.spacing.s5),
            )
        }
    }
}
