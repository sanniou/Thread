package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * `ChatChannelHeaderV2.canRemoveMembers` is nullable on purpose: when the response carried no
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
internal fun ChatMembersSheetV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val actions = state.memberActions
    val canRemove = state.channel?.canRemoveMembers == true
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
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.ToggleAddMembers) },
                    text = if (actions.addOpen) "收起" else "添加成员",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                if (state.channel?.isGroupDm == true) {
                    ThreadButton(
                        onClick = { onEvent(ChatConversationEventV2.ToggleRename) },
                        text = if (actions.renameOpen) "收起" else "改名",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
            if (actions.addOpen) {
                AddMembersFormV2(state = state, onEvent = onEvent)
            }
            if (actions.renameOpen) {
                RenameChannelFormV2(state = state, onEvent = onEvent)
            }
            actions.error?.let { message ->
                Text(
                    text = message,
                    style = ThreadThemeV2.typography.meta,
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
                            if (canRemove && member.userId.isNotBlank()) {
                                ThreadButton(
                                    onClick = {
                                        onEvent(
                                            ChatConversationEventV2.RequestRemoveMember(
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
            onDismiss = { onEvent(ChatConversationEventV2.CancelRemoveMember) },
            dismissContentDescription = "取消移除",
            actions = {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.CancelRemoveMember) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.ConfirmRemoveMember) },
                    text = "移除",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                )
            },
        ) {
            Text(
                text = "该成员会被移出频道；历史消息仍留在服务器上。",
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
private fun AddMembersFormV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val actions = state.memberActions
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadThemeV2.spacing.s2)
            .testTag(CHAT_ADD_MEMBERS_FORM_TAG),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        ThreadTextField(
            value = actions.addText,
            onValueChange = { onEvent(ChatConversationEventV2.AddMembersTextChanged(it)) },
            label = "要添加的用户名",
            placeholder = "用户名，多个用逗号或空格分隔",
            enabled = !actions.adding,
            contentDescription = "要添加的频道成员",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.SubmitAddMembers) },
                text = "添加",
                size = ThreadButtonSize.Compact,
                loading = actions.adding,
                enabled = actions.addUsernames.isNotEmpty() && !actions.adding,
            )
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.ToggleAddMembers) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !actions.adding,
            )
        }
    }
}

@Composable
private fun RenameChannelFormV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val actions = state.memberActions
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadThemeV2.spacing.s2)
            .testTag(CHAT_RENAME_CHANNEL_FORM_TAG),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        ThreadTextField(
            value = actions.renameText,
            onValueChange = { onEvent(ChatConversationEventV2.RenameTextChanged(it)) },
            label = "频道名称",
            placeholder = "群聊名称",
            enabled = !actions.renaming,
            contentDescription = "群聊频道名称",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.SubmitRename) },
                text = "保存",
                size = ThreadButtonSize.Compact,
                loading = actions.renaming,
                enabled = actions.renameText.isNotBlank() && !actions.renaming,
            )
            ThreadButton(
                onClick = { onEvent(ChatConversationEventV2.ToggleRename) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !actions.renaming,
            )
        }
    }
}
