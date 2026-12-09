package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHAT_NEW_CHAT_SHEET_TAG = "chat-new-chat-sheet"

/**
 * New conversation: one or more recipients plus an optional name.
 *
 * This is the reference's only "create a group" path — the server makes a group DM when more than
 * two participants (including the caller) are involved or a name is given
 * (`CFluxDo/lib/services/discourse/_chat.dart:36-63`, `lib/pages/chat/new_chat_sheet.dart:24-40`).
 * There is no channel-group-upgrade endpoint, so a group is created rather than converted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatNewChatSheet(
    dialog: ChatNewChatDialog,
    creating: Boolean,
    onEvent: (ChatListEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "新建会话",
        subtitle = if (dialog.isGroup) "多位收件人将创建群聊私信" else "一位收件人将创建一对一会话",
        onDismiss = { onEvent(ChatListEvent.DismissNewChat) },
        dismissContentDescription = "取消新建会话",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatListEvent.DismissNewChat) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !creating,
            )
            ThreadButton(
                onClick = { onEvent(ChatListEvent.SubmitNewChat) },
                text = if (dialog.isGroup) "创建群聊" else "开始会话",
                size = ThreadButtonSize.Compact,
                enabled = dialog.canSubmit && !creating,
                loading = creating,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(CHAT_NEW_CHAT_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadTextField(
                value = dialog.recipients,
                onValueChange = { onEvent(ChatListEvent.NewChatRecipientsChanged(it)) },
                label = "收件人",
                placeholder = "用逗号或空格分隔用户名",
                appearance = ThreadTextFieldAppearance.Boxed,
                enabled = !creating,
                modifier = Modifier.fillMaxWidth(),
            )
            if (dialog.recipientList.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(spacing.s1),
                ) {
                    dialog.recipientList.forEach { name ->
                        ThreadChip(label = "@$name", onClick = {})
                    }
                }
            }
            ThreadTextField(
                value = dialog.name,
                onValueChange = { onEvent(ChatListEvent.NewChatNameChanged(it)) },
                label = "群聊名称（可选）",
                placeholder = "留空则按人数自动决定",
                appearance = ThreadTextFieldAppearance.Boxed,
                enabled = !creating,
                modifier = Modifier.fillMaxWidth(),
            )
            dialog.duplicateRecipients.takeIf { it.isNotEmpty() }?.let { duplicates ->
                Text(
                    text = "收件人重复：${duplicates.joinToString("、")}",
                    style = ThreadTheme.typography.micro,
                    color = ThreadTheme.colors.danger,
                )
            }
            dialog.selfRecipient?.let { self ->
                Text(
                    text = "不能把自己加进新会话：@$self",
                    style = ThreadTheme.typography.micro,
                    color = ThreadTheme.colors.danger,
                )
            }
            dialog.error?.let { error ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = error,
                        style = ThreadTheme.typography.micro,
                        color = ThreadTheme.colors.danger,
                        modifier = Modifier.padding(top = spacing.s1),
                    )
                }
            }
        }
    }
}
