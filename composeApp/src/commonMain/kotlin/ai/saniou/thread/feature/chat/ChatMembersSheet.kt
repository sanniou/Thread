package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

internal const val CHAT_MEMBERS_SHEET_TAG = "chat-members-sheet"
internal const val CHAT_ADD_MEMBERS_FORM_TAG = "chat-add-members-form"
internal const val CHAT_RENAME_CHANNEL_FORM_TAG = "chat-rename-channel-form"

/**
 * Channel members: read, search, add and (permission-gated) remove.
 *
 * Removal is offered only when the channel payload's own `meta.can_remove_members` is `true`.
 * `ChatChannelHeader.canRemoveMembers` is nullable on purpose: when the response carried no
 * permission flag the action is hidden instead of guessed from a role or a channel kind. Adding
 * is always offered because the server itself enforces who may invite; its 403/422 text is shown
 * verbatim in the form.
 *
 * Rename is offered only for a group DM, matching
 * `CFluxDo/lib/pages/chat/chat_channel_info_page.dart:347-357` (the reference shows the rename
 * control when `chatable.group` is true, and the server allows any participant to rename). The
 * `PUT /chat/api/channels/{id}` call itself is `_chat.dart:597-615`.
 */
@Composable
internal fun ChatMembersSheet(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val actions = state.memberActions
    val canRemove = state.channel?.canRemoveMembers == true
    ThreadSheetScaffold(
        title = "频道成员",
        subtitle = "成员列表来自来源；搜索按用户名过滤。",
        onDismiss = { onEvent(ChatConversationEvent.ToggleMembers) },
        dismissContentDescription = "关闭频道成员",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.ToggleMembers) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
        modifier = Modifier.testTag(CHAT_MEMBERS_SHEET_TAG),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = spacing.s5)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSearchField(
                    value = state.membersQuery,
                    onValueChange = {
                        onEvent(ChatConversationEvent.MembersQueryChanged(it))
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = "按用户名搜索成员",
                    onSearch = { onEvent(ChatConversationEvent.SubmitMembersQuery) },
                    loading = state.membersLoading,
                    clearContentDescription = "清除成员搜索",
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.SubmitMembersQuery) },
                    text = "搜索",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.ToggleAddMembers) },
                    text = if (actions.addOpen) "收起" else "添加成员",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                if (state.channel?.isGroupDm == true) {
                    ThreadButton(
                        onClick = { onEvent(ChatConversationEvent.ToggleRename) },
                        text = if (actions.renameOpen) "收起" else "改名",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
            if (actions.addOpen) {
                AddMembersForm(state = state, onEvent = onEvent)
            }
            if (actions.renameOpen) {
                RenameChannelForm(state = state, onEvent = onEvent)
            }
            actions.error?.let { message ->
                Text(
                    text = message,
                    style = ThreadTheme.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = spacing.s2),
                )
            }
            when {
                state.membersLoading && state.members.isEmpty() -> Box(
                    Modifier.fillMaxWidth().padding(spacing.s6),
                    contentAlignment = Alignment.Center,
                ) { ThreadSpinner() }

                state.membersError != null -> Text(
                    text = state.membersError,
                    style = ThreadTheme.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                state.members.isEmpty() && state.membersSearched -> Text(
                    text = "没有匹配的成员。",
                    style = ThreadTheme.typography.uiBody,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                else -> Column(Modifier.fillMaxWidth()) {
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
                                size = ThreadAvatarSize.Sm,
                                contentDescription = null,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = member.displayName,
                                    style = ThreadTheme.typography.label,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "@${member.username}",
                                    style = ThreadTheme.typography.micro,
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
                            if (canRemove && member.userId.isNotBlank()) {
                                ThreadButton(
                                    onClick = {
                                        onEvent(
                                            ChatConversationEvent.RequestRemoveMember(
                                                member.userId,
                                            ),
                                        )
                                    },
                                    text = "移除",
                                    variant = ThreadButtonVariant.Destructive,
                                    size = ThreadButtonSize.Compact,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    state.memberActions.pendingRemoveId?.let { userId ->
        val member = state.members.firstOrNull { it.userId == userId }
        ThreadSheetScaffold(
            title = "移除成员？",
            subtitle = member?.let { "@${it.username}" } ?: userId,
            onDismiss = { onEvent(ChatConversationEvent.CancelRemoveMember) },
            dismissContentDescription = "取消移除",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.CancelRemoveMember) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.ConfirmRemoveMember) },
                    text = "移除",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                )
            },
        ) {
            Text(
                text = "该成员会被移出频道；历史消息仍留在服务器上。",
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
private fun AddMembersForm(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val actions = state.memberActions
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s2)
            .testTag(CHAT_ADD_MEMBERS_FORM_TAG),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        ThreadTextField(
            value = actions.addText,
            onValueChange = { onEvent(ChatConversationEvent.AddMembersTextChanged(it)) },
            label = "要添加的用户名",
            placeholder = "用户名，多个用逗号或空格分隔",
            enabled = !actions.adding,
            contentDescription = "要添加的频道成员",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.SubmitAddMembers) },
                text = "添加",
                size = ThreadButtonSize.Compact,
                loading = actions.adding,
                enabled = actions.addUsernames.isNotEmpty() && !actions.adding,
            )
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.ToggleAddMembers) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !actions.adding,
            )
        }
    }
}

@Composable
private fun RenameChannelForm(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val actions = state.memberActions
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s2)
            .testTag(CHAT_RENAME_CHANNEL_FORM_TAG),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        ThreadTextField(
            value = actions.renameText,
            onValueChange = { onEvent(ChatConversationEvent.RenameTextChanged(it)) },
            label = "频道名称",
            placeholder = "群聊名称",
            enabled = !actions.renaming,
            contentDescription = "群聊频道名称",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.SubmitRename) },
                text = "保存",
                size = ThreadButtonSize.Compact,
                loading = actions.renaming,
                enabled = actions.renameText.isNotBlank() && !actions.renaming,
            )
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.ToggleRename) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !actions.renaming,
            )
        }
    }
}
