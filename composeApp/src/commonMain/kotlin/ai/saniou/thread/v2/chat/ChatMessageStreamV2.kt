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

/* ------------------------------------------------------------------------- */
/* Message stream                                                             */
/* ------------------------------------------------------------------------- */

@Composable
internal fun ChatMessageStreamV2(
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
internal fun ChatLoadPastItemV2(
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
internal fun ChatLoadFutureItemV2(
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
internal fun ChatLastReadDividerV2() {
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
