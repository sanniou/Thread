package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSearchGlyphV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val CHAT_CONVERSATION_PAGE_TAG = "v2-chat-conversation-page"
internal const val MESSAGE_LIST_TAG = "chat-message-list"
internal const val COMPOSER_FIELD_TAG = "chat-composer-field"
internal const val SEND_BUTTON_TAG = "chat-send-button"
private const val LAST_READ_TAG = "chat-last-read-marker"

/**
 * T2 / one chat conversation. The page owns its own 56dp header (the shell hides
 * its reading header for this route), the chronological message window, paging in
 * both directions and the composer.
 *
 * Stateless: [state] comes from [ChatConversationStoreV2], every interaction is a
 * [ChatConversationEventV2]. Enter inserts a newline; Ctrl/⌘+Enter sends.
 */
@Composable
fun ChatConversationPaneV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val listState = rememberLazyListState()
    // One leading paging item keeps message index arithmetic stable.
    val leadingItems = 1

    LaunchedEffect(state.messages.firstOrNull()?.id, state.focusMessageId) {
        if (state.messages.isEmpty()) return@LaunchedEffect
        if (state.focusMessageId != null) return@LaunchedEffect
        listState.scrollToItem(
            (state.messages.lastIndex + leadingItems).coerceAtLeast(0),
        )
    }
    LaunchedEffect(state.focusMessageId) {
        val focus = state.focusMessageId ?: return@LaunchedEffect
        val index = state.messages.indexOfFirst { it.id == focus }
        if (index >= 0) listState.animateScrollToItem(index + leadingItems)
    }
    LaunchedEffect(state.pendingSendSeq) {
        if (state.pendingSendSeq <= 0 || state.messages.isEmpty()) return@LaunchedEffect
        listState.animateScrollToItem(state.messages.lastIndex + leadingItems)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(CHAT_CONVERSATION_PAGE_TAG)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) {
                    return@onPreviewKeyEvent false
                }
                // Sheets and edit mode are page-local overlays; Esc closes the
                // topmost one before the shell turns it into navigation back.
                when {
                    state.confirmDeleteId != null -> {
                        onEvent(ChatConversationEventV2.CancelDelete)
                        true
                    }

                    state.searchOpen -> {
                        onEvent(ChatConversationEventV2.CloseSearch)
                        true
                    }

                    state.membersOpen -> {
                        onEvent(ChatConversationEventV2.ToggleMembers)
                        true
                    }

                    state.pinsOpen -> {
                        onEvent(ChatConversationEventV2.TogglePins)
                        true
                    }

                    state.threadPanelOpen -> {
                        onEvent(ChatConversationEventV2.ToggleThreadPanel)
                        true
                    }

                    state.composer.isEditing -> {
                        onEvent(ChatConversationEventV2.CancelEdit)
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            ChatConversationHeaderV2(state = state, onEvent = onEvent, onBack = onBack)
            ThreadDivider()
            state.bannerMessage?.let { message ->
                ChatConversationBannerV2(
                    message = message,
                    isError = state.bannerIsError,
                    onDismiss = { onEvent(ChatConversationEventV2.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> ChatConversationSkeletonV2()
                    state.phase == ChatConversationPhaseV2.Error &&
                        state.messages.isEmpty() -> ThreadErrorState(
                        title = "加载聊天消息失败",
                        message = state.activeError,
                        onRetry = { onEvent(ChatConversationEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.messages.isEmpty() -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "这个频道还没有消息",
                        body = "发送第一条消息，或回到列表选择其他频道。",
                    )

                    else -> ChatMessageStreamV2(
                        state = state,
                        listState = listState,
                        onEvent = onEvent,
                    )
                }
            }
            ChatComposerBarV2(state = state, onEvent = onEvent)
        }
    }

    if (state.threadPanelOpen) {
        ChatThreadsSheetV2(state = state, onEvent = onEvent)
    }
    if (state.pinsOpen) {
        ChatPinsSheetV2(state = state, onEvent = onEvent)
    }
    if (state.membersOpen) {
        ChatMembersSheetV2(state = state, onEvent = onEvent)
    }
    if (state.searchOpen) {
        ChatSearchSheetV2(state = state, onEvent = onEvent)
    }
    state.pendingDelete?.let { message ->
        ThreadSheetScaffold(
            title = "删除这条消息？",
            subtitle = message.excerpt,
            onDismiss = { onEvent(ChatConversationEventV2.CancelDelete) },
            dismissContentDescription = "取消删除",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.CancelDelete) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !state.deleting,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.ConfirmDelete) },
                    text = "删除",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                    loading = state.deleting,
                )
            },
        ) {
            Text(
                text = "消息会从频道中删除；你可以在同一位置使用「恢复」把它恢复。",
                style = ThreadThemeV2.typography.uiBody,
                color = ThreadThemeV2.colors.inkSecondary,
                modifier = Modifier.padding(
                    start = ThreadThemeV2.spacing.s6,
                    end = ThreadThemeV2.spacing.s6,
                    bottom = ThreadThemeV2.spacing.s4,
                ),
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Header                                                                     */
/* ------------------------------------------------------------------------- */

@Composable
private fun ChatConversationHeaderV2(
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

/* ------------------------------------------------------------------------- */
/* Message stream                                                             */
/* ------------------------------------------------------------------------- */

@Composable
private fun ChatMessageStreamV2(
    state: ChatConversationStateV2,
    listState: LazyListState,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val readIndex = if (state.showsLastReadMarker) state.lastReadIndex else -1
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag(MESSAGE_LIST_TAG),
        contentPadding = PaddingValues(bottom = spacing.s4),
    ) {
        item(key = "chat-load-past") {
            ChatLoadPastItemV2(state = state, onEvent = onEvent)
        }
        itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
            if (index == readIndex) {
                ChatLastReadDividerV2()
            }
            ChatMessageRowV2(
                message = message,
                replyTarget = message.replyToId?.let(state::message),
                onEvent = onEvent,
            )
        }
        item(key = "chat-load-future") {
            ChatLoadFutureItemV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ChatLoadPastItemV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    if (!state.canLoadPast) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
        horizontalArrangement = Arrangement.Center,
    ) {
        if (state.loadingWindow == ChatWindowModeV2.Past) {
            ThreadSpinner(size = 16.dp)
        } else {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.LoadPast) },
                text = "加载更早的消息",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
private fun ChatLoadFutureItemV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    if (!state.canLoadFuture) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
        horizontalArrangement = Arrangement.Center,
    ) {
        if (state.loadingWindow == ChatWindowModeV2.Future) {
            ThreadSpinner(size = 16.dp)
        } else {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.LoadFuture) },
                text = "加载更新的消息",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
private fun ChatLastReadDividerV2() {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s2)
            .testTag(LAST_READ_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(colors.accentSoft),
        )
        Text(
            text = "上次阅读到这里",
            style = ThreadThemeV2.typography.micro,
            color = colors.accent,
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(colors.accentSoft),
        )
    }
}

@Composable
private fun ChatMessageRowV2(
    message: ChatMessageV2,
    replyTarget: ChatMessageV2?,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    val background = if (message.own) colors.accentSoft else androidx.compose.ui.graphics.Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat-message-${message.id}")
            .background(background)
            .padding(horizontal = spacing.s5, vertical = spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        verticalAlignment = Alignment.Top,
    ) {
        ThreadAvatar(
            name = message.authorName.ifBlank { "?" },
            size = ThreadAvatarSizeV2.Sm,
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = if (message.own) {
                        "${message.authorName.ifBlank { "我" }}（我）"
                    } else {
                        message.authorName.ifBlank { "未知用户" }
                    },
                    style = typography.label,
                    color = if (message.own) colors.onAccentSoft else colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.timeLabel.isNotBlank()) {
                    Text(
                        text = message.timeLabel,
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
                if (message.pinned) {
                    ThreadBadge(text = "置顶", tone = ThreadBadgeTone.Warn)
                }
                if (message.edited) {
                    ThreadBadge(text = "已编辑", tone = ThreadBadgeTone.Neutral)
                }
                if (message.deleted) {
                    ThreadBadge(text = "已删除", tone = ThreadBadgeTone.Neutral)
                }
                Box(Modifier.weight(1f))
                ThreadPopoverMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    items = chatMessageMenuItems(message, onEvent) { menuOpen = false },
                    anchor = {
                        ThreadIconButton(
                            contentDescription = "消息操作：${message.authorName}",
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
            }
            replyTarget?.let { target ->
                Text(
                    text = "回复 @${target.authorName}：${target.excerpt}",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                text = if (message.deleted) "消息已删除" else message.body,
                style = typography.uiBody,
                color = when {
                    message.deleted -> colors.inkMuted
                    message.deleted.not() && message.own -> colors.onAccentSoft
                    else -> colors.ink
                },
                fontStyle = if (message.deleted) FontStyle.Italic else FontStyle.Normal,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (message.threadId != null) {
                Text(
                    text = "线程消息",
                    style = typography.micro,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (message.pending) {
                Text(
                    text = "发送中…",
                    style = typography.micro,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (message.reactions.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = spacing.s1),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                ) {
                    message.reactions.forEach { reaction ->
                        ChatReactionPillV2(
                            reaction = reaction,
                            onClick = {
                                onEvent(
                                    ChatConversationEventV2.ToggleReaction(
                                        messageId = message.id,
                                        emoji = reaction.emoji,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun chatMessageMenuItems(
    message: ChatMessageV2,
    onEvent: (ChatConversationEventV2) -> Unit,
    dismiss: () -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    if (!message.pending && !message.deleted) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "👍 赞",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleReaction(message.id, "👍"))
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = "❤️ 喜欢",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleReaction(message.id, "❤️"))
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = "😂 笑",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleReaction(message.id, "😂"))
                },
            ),
        )
        add(ThreadPopoverEntryV2.Divider)
    }
    if (message.body.isNotBlank() && !message.deleted) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "复制消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.CopyMessage(message.id))
                },
            ),
        )
    }
    message.threadId?.let { threadId ->
        add(
            ThreadPopoverEntryV2.Item(
                label = "在此线程中回复",
                onClick = {
                    dismiss()
                    onEvent(
                        ChatConversationEventV2.ReplyInThread(
                            threadId = threadId,
                            title = message.excerpt,
                        ),
                    )
                },
            ),
        )
    }
    if (!message.deleted && !message.pending) {
        add(
            ThreadPopoverEntryV2.Item(
                label = if (message.pinned) "取消置顶" else "置顶消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.TogglePin(message.id))
                },
            ),
        )
    }
    if (message.canEdit) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "编辑消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.StartEdit(message.id))
                },
            ),
        )
    }
    if (message.canDelete) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "删除消息",
                destructive = true,
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.RequestDelete(message.id))
                },
            ),
        )
    }
    if (message.canRestore) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "恢复消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.RestoreMessage(message.id))
                },
            ),
        )
    }
}

@Composable
private fun ChatReactionPillV2(
    reaction: ChatReactionV2,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    Box(
        modifier = Modifier
            .heightIn(min = 28.dp)
            .background(
                color = if (reaction.reacted) colors.accentSoft else colors.surfaceSunken,
                shape = RoundedCornerShape(ThreadThemeV2.radii.full),
            )
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "表情回应 ${reaction.emoji} ${reaction.count}"
            }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${reaction.emoji} ${reaction.count}",
            style = ThreadThemeV2.typography.micro,
            color = if (reaction.reacted) colors.onAccentSoft else colors.inkSecondary,
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Composer                                                                   */
/* ------------------------------------------------------------------------- */

@Composable
private fun ChatComposerBarV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val composer = state.composer
    val failed = composer.failed

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .imePadding()
            .onPreviewKeyEvent { event ->
                val sendCombo = event.type == KeyEventType.KeyDown &&
                    event.key == Key.Enter &&
                    (event.isCtrlPressed || event.isMetaPressed)
                if (sendCombo) {
                    onEvent(ChatConversationEventV2.Send)
                    true
                } else {
                    false
                }
            },
    ) {
        ThreadDivider()
        if (failed != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.dangerSoft)
                    .padding(start = spacing.s5, end = spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = if (failed.threadId != null) {
                        "线程回复发送失败"
                    } else {
                        "消息发送失败"
                    },
                    style = typography.meta,
                    color = colors.danger,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.RetryFailedSend) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.DiscardFailedSend) },
                    text = "丢弃",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
        if (composer.isEditing) {
            ChatComposerTargetV2(
                label = "正在编辑消息",
                onClear = { onEvent(ChatConversationEventV2.CancelEdit) },
                clearDescription = "取消编辑",
            )
        }
        composer.threadTitle?.let { title ->
            ChatComposerTargetV2(
                label = "线程：$title",
                onClear = { onEvent(ChatConversationEventV2.ClearThreadTarget) },
                clearDescription = "取消线程回复",
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadAvatar(
                name = "我",
                size = ThreadAvatarSizeV2.Sm,
                contentDescription = null,
            )
            Column(modifier = Modifier.weight(1f)) {
                ThreadTextField(
                    value = composer.text,
                    onValueChange = { onEvent(ChatConversationEventV2.ComposerChanged(it)) },
                    modifier = Modifier.fillMaxWidth().testTag(COMPOSER_FIELD_TAG),
                    placeholder = when {
                        composer.isEditing -> "编辑消息…"
                        composer.threadId != null -> "回复线程…"
                        else -> "发消息…（Enter 换行，Ctrl/⌘+Enter 发送）"
                    },
                    appearance = ThreadTextFieldAppearanceV2.Composer,
                    singleLine = false,
                    readOnly = composer.sending,
                    contentDescription = "消息内容",
                    fieldModifier = Modifier.heightIn(min = 44.dp, max = 140.dp),
                )
                Text(
                    text = if (composer.isEditing) {
                        "Enter 换行 · Ctrl/⌘+Enter 保存"
                    } else {
                        "Enter 换行 · Ctrl/⌘+Enter 发送"
                    },
                    style = typography.micro,
                    color = colors.inkMuted,
                )
            }
            ThreadIconButton(
                contentDescription = when {
                    composer.isEditing -> "保存修改"
                    composer.sending -> "正在发送"
                    else -> "发送消息"
                },
                onClick = { onEvent(ChatConversationEventV2.Send) },
                enabled = composer.canSend,
                loading = composer.sending,
                emphasis = ThreadIconButtonEmphasisV2.Solid,
                size = ThreadIconButtonSizeV2.Large,
                modifier = Modifier.testTag(SEND_BUTTON_TAG),
            ) {
                Text(
                    text = "➤",
                    style = typography.sectionTitle,
                    color = if (composer.canSend) colors.onAccent else colors.inkDisabled,
                )
            }
        }
    }
}

@Composable
private fun ChatComposerTargetV2(
    label: String,
    onClear: () -> Unit,
    clearDescription: String,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = label,
            style = ThreadThemeV2.typography.micro,
            color = colors.onAccentSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .background(
                    colors.accentSoft,
                    RoundedCornerShape(ThreadThemeV2.radii.xs),
                )
                .padding(horizontal = spacing.s2, vertical = 3.dp),
        )
        ThreadIconButton(
            contentDescription = clearDescription,
            onClick = onClear,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = ThreadThemeV2.typography.label, color = colors.inkMuted)
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Sheets                                                                     */
/* ------------------------------------------------------------------------- */

@Composable
private fun ChatThreadsSheetV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "消息线程",
        subtitle = "来源返回的回复链；回复会带上线程 id 发送。",
        onDismiss = { onEvent(ChatConversationEventV2.ToggleThreadPanel) },
        dismissContentDescription = "关闭消息线程",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.ToggleThreadPanel) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when {
            state.threadsLoading -> Box(
                Modifier.fillMaxWidth().padding(spacing.s6),
                contentAlignment = Alignment.Center,
            ) { ThreadSpinner() }

            state.threadsError != null -> ThreadErrorState(
                title = "读取消息线程失败",
                message = state.threadsError,
                onRetry = { onEvent(ChatConversationEventV2.ReloadThreads) },
            )

            state.threads.isEmpty() -> Text(
                text = "这个频道还没有线程。",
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
                state.threads.forEach { thread ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.s2)
                            .clickable {
                                thread.originalMessageId?.let { id ->
                                    onEvent(ChatConversationEventV2.JumpToMessage(id))
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = thread.title.ifBlank { "线程 ${thread.id}" },
                                style = ThreadThemeV2.typography.label,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = thread.metaLabel,
                                style = ThreadThemeV2.typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ThreadButton(
                            onClick = {
                                onEvent(
                                    ChatConversationEventV2.ReplyInThread(
                                        threadId = thread.id,
                                        title = thread.title.ifBlank { "线程 ${thread.id}" },
                                    ),
                                )
                                onEvent(ChatConversationEventV2.ToggleThreadPanel)
                            },
                            text = "回复",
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
private fun ChatPinsSheetV2(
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

@Composable
private fun ChatMembersSheetV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "频道成员",
        subtitle = "成员列表来自来源；搜索按用户名过滤。",
        onDismiss = { onEvent(ChatConversationEventV2.ToggleMembers) },
        dismissContentDescription = "关闭频道成员",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.ToggleMembers) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = spacing.s5)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSearchField(
                    value = state.membersQuery,
                    onValueChange = {
                        onEvent(ChatConversationEventV2.MembersQueryChanged(it))
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = "按用户名搜索成员",
                    onSearch = { onEvent(ChatConversationEventV2.SubmitMembersQuery) },
                    loading = state.membersLoading,
                    clearContentDescription = "清除成员搜索",
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.SubmitMembersQuery) },
                    text = "搜索",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                )
            }
            when {
                state.membersLoading && state.members.isEmpty() -> Box(
                    Modifier.fillMaxWidth().padding(spacing.s6),
                    contentAlignment = Alignment.Center,
                ) { ThreadSpinner() }

                state.membersError != null -> Text(
                    text = state.membersError,
                    style = ThreadThemeV2.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                state.members.isEmpty() && state.membersSearched -> Text(
                    text = "没有匹配的成员。",
                    style = ThreadThemeV2.typography.uiBody,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                else -> Column {
                    state.members.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.s2),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                        ) {
                            ThreadAvatar(
                                name = member.displayName,
                                size = ThreadAvatarSizeV2.Sm,
                                contentDescription = null,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = member.displayName,
                                    style = ThreadThemeV2.typography.label,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "@${member.username}",
                                    style = ThreadThemeV2.typography.micro,
                                    color = colors.inkMuted,
                                    maxLines = 1,
                                )
                            }
                            if (member.following) {
                                ThreadBadge(text = "已关注", tone = ThreadBadgeTone.Ok)
                            }
                            if (member.muted) {
                                ThreadBadge(text = "已静音", tone = ThreadBadgeTone.Neutral)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatSearchSheetV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "搜索频道消息",
        subtitle = "来源服务器搜索当前频道；结果可以跳回消息窗口。",
        onDismiss = { onEvent(ChatConversationEventV2.ToggleSearch) },
        dismissContentDescription = "关闭频道搜索",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.ToggleSearch) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = spacing.s5)) {
            ThreadSearchField(
                value = state.searchQuery,
                onValueChange = { onEvent(ChatConversationEventV2.SearchQueryChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "搜索当前频道的消息",
                onSearch = { onEvent(ChatConversationEventV2.SubmitSearch) },
                loading = state.searchLoading,
                clearContentDescription = "清除频道搜索",
            )
            when {
                state.searchLoading -> Box(
                    Modifier.fillMaxWidth().padding(spacing.s6),
                    contentAlignment = Alignment.Center,
                ) { ThreadSpinner() }

                state.searchError != null -> Text(
                    text = state.searchError,
                    style = ThreadThemeV2.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                state.searchRan && state.searchResults.isEmpty() -> Text(
                    text = "没有匹配的消息。",
                    style = ThreadThemeV2.typography.uiBody,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                else -> Column {
                    state.searchResults.forEach { message ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onEvent(
                                        ChatConversationEventV2.OpenSearchResult(message.id),
                                    )
                                }
                                .padding(vertical = spacing.s2),
                        ) {
                            Text(
                                text = "${message.authorName} · ${message.timeLabel}",
                                style = ThreadThemeV2.typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                            )
                            Text(
                                text = message.body,
                                style = ThreadThemeV2.typography.uiBody,
                                color = colors.ink,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatConversationBannerV2(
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
                shape = RoundedCornerShape(ThreadThemeV2.radii.sm),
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
private fun ChatConversationSkeletonV2() {
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = ThreadThemeV2.spacing.s4),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s3),
    ) {
        repeat(4) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThreadThemeV2.spacing.s5),
                horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s3),
            ) {
                Box(
                    Modifier
                        .size(24.dp)
                        .background(
                            ThreadThemeV2.colors.surfaceSunken,
                            RoundedCornerShape(ThreadThemeV2.radii.full),
                        ),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s1),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.3f)
                            .heightIn(min = 10.dp)
                            .background(ThreadThemeV2.colors.surfaceSunken),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.8f)
                            .heightIn(min = 14.dp)
                            .background(ThreadThemeV2.colors.surfaceSunken),
                    )
                }
            }
        }
    }
}
