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
/* Sheets                                                                     */
/* ------------------------------------------------------------------------- */

@Composable
internal fun ChatThreadsSheetV2(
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
internal fun ChatPinsSheetV2(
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
internal fun ChatMembersSheetV2(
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
