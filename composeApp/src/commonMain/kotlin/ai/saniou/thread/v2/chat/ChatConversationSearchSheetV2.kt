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


@Composable
internal fun ChatSearchSheetV2(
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
