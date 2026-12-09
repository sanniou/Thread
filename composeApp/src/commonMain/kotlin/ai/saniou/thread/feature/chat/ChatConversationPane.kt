package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonEmphasis
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSearchGlyph
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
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

internal const val CHAT_CONVERSATION_PAGE_TAG = "thread-chat-conversation-page"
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
 * Stateless: [state] comes from [ChatConversationStore], every interaction is a
 * [ChatConversationEvent]. Enter inserts a newline; Ctrl/⌘+Enter sends.
 */
@Composable
fun ChatConversationPane(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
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
                        onEvent(ChatConversationEvent.CancelDelete)
                        true
                    }

                    state.flagDialog.isOpen -> {
                        onEvent(ChatConversationEvent.CloseFlag)
                        true
                    }

                    state.memberActions.pendingRemoveId != null -> {
                        onEvent(ChatConversationEvent.CancelRemoveMember)
                        true
                    }

                    state.threadDetail.openThreadId != null -> {
                        onEvent(ChatConversationEvent.CloseThread)
                        true
                    }

                    state.summaryOpen -> {
                        onEvent(ChatConversationEvent.ToggleSummary)
                        true
                    }

                    state.searchOpen -> {
                        onEvent(ChatConversationEvent.CloseSearch)
                        true
                    }

                    state.membersOpen -> {
                        onEvent(ChatConversationEvent.ToggleMembers)
                        true
                    }

                    state.pinsOpen -> {
                        onEvent(ChatConversationEvent.TogglePins)
                        true
                    }

                    state.threadPanelOpen -> {
                        onEvent(ChatConversationEvent.ToggleThreadPanel)
                        true
                    }

                    state.composer.isEditing -> {
                        onEvent(ChatConversationEvent.CancelEdit)
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            ChatConversationHeader(state = state, onEvent = onEvent, onBack = onBack)
            ThreadDivider()
            state.bannerMessage?.let { message ->
                ChatConversationBanner(
                    message = message,
                    isError = state.bannerIsError,
                    onDismiss = { onEvent(ChatConversationEvent.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> ChatConversationSkeleton()
                    state.phase == ChatConversationPhase.Error &&
                        state.messages.isEmpty() -> ThreadErrorState(
                        title = "加载聊天消息失败",
                        message = state.activeError,
                        onRetry = { onEvent(ChatConversationEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.messages.isEmpty() -> ThreadEmptyState(
                        reason = ThreadEmptyReason.NoContent,
                        title = "这个频道还没有消息",
                        body = "发送第一条消息，或回到列表选择其他频道。",
                    )

                    else -> ChatMessageStream(
                        state = state,
                        listState = listState,
                        onEvent = onEvent,
                    )
                }
            }
            ChatComposerBar(state = state, onEvent = onEvent)
        }
    }

    if (state.threadPanelOpen) {
        ChatThreadsSheet(state = state, onEvent = onEvent)
    }
    val flagTarget = state.flagDialog.messageId?.let(state::message)
    if (state.flagDialog.isOpen && flagTarget != null) {
        ChatFlagSheet(
            message = flagTarget,
            dialog = state.flagDialog,
            onEvent = onEvent,
        )
    }
    if (state.pinsOpen) {
        ChatPinsSheet(state = state, onEvent = onEvent)
    }
    if (state.membersOpen) {
        ChatMembersSheet(state = state, onEvent = onEvent)
    }
    if (state.searchOpen) {
        ChatSearchSheet(state = state, onEvent = onEvent)
    }
    if (state.summaryOpen && state.aiSummarySupported) {
        ChatAiSummarySheet(state = state, onEvent = onEvent)
    }
    state.pendingDelete?.let { message ->
        ThreadSheetScaffold(
            title = "删除这条消息？",
            subtitle = message.excerpt,
            onDismiss = { onEvent(ChatConversationEvent.CancelDelete) },
            dismissContentDescription = "取消删除",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.CancelDelete) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !state.deleting,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.ConfirmDelete) },
                    text = "删除",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                    loading = state.deleting,
                )
            },
        ) {
            Text(
                text = "消息会从频道中删除；你可以在同一位置使用「恢复」把它恢复。",
                style = ThreadTheme.typography.uiBody,
                color = ThreadTheme.colors.inkSecondary,
                modifier = Modifier.padding(
                    start = ThreadTheme.spacing.s6,
                    end = ThreadTheme.spacing.s6,
                    bottom = ThreadTheme.spacing.s4,
                ),
            )
        }
    }
}
