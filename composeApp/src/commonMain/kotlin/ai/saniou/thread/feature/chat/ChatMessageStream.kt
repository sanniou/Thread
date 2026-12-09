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

/* ------------------------------------------------------------------------- */
/* Message stream                                                             */
/* ------------------------------------------------------------------------- */

@Composable
internal fun ChatMessageStream(
    state: ChatConversationState,
    listState: LazyListState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val readIndex = if (state.showsLastReadMarker) state.lastReadIndex else -1
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag(MESSAGE_LIST_TAG),
        contentPadding = PaddingValues(bottom = spacing.s4),
    ) {
        item(key = "chat-load-past") {
            ChatLoadPastItem(state = state, onEvent = onEvent)
        }
        itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
            if (index == readIndex) {
                ChatLastReadDivider()
            }
            ChatMessageRow(
                message = message,
                replyTarget = message.replyToId?.let(state::message),
                onEvent = onEvent,
            )
        }
        item(key = "chat-load-future") {
            ChatLoadFutureItem(state = state, onEvent = onEvent)
        }
    }
}

@Composable
internal fun ChatLoadPastItem(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    if (!state.canLoadPast) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
        horizontalArrangement = Arrangement.Center,
    ) {
        if (state.loadingWindow == ChatWindowMode.Past) {
            ThreadSpinner(size = 16.dp)
        } else {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.LoadPast) },
                text = "加载更早的消息",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
internal fun ChatLoadFutureItem(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    if (!state.canLoadFuture) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
        horizontalArrangement = Arrangement.Center,
    ) {
        if (state.loadingWindow == ChatWindowMode.Future) {
            ThreadSpinner(size = 16.dp)
        } else {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.LoadFuture) },
                text = "加载更新的消息",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
internal fun ChatLastReadDivider() {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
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
            style = ThreadTheme.typography.micro,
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
