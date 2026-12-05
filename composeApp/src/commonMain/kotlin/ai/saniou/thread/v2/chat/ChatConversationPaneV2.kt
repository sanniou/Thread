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
internal const val ATTACH_BUTTON_TAG = "chat-attach-button"
internal const val TYPING_LABEL_TAG = "chat-typing-label"
internal const val LAST_READ_TAG = "chat-last-read-marker"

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

                    state.summaryOpen -> {
                        onEvent(ChatConversationEventV2.ToggleSummary)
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
    if (state.summaryOpen && state.aiSummarySupported) {
        ChatAiSummarySheetV2(state = state, onEvent = onEvent)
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

