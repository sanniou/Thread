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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHAT_COMPOSE_SHEET_TAG = "chat-compose-pm-sheet"

/**
 * Compose a private message.
 *
 * Creating a *new conversation* (including a group DM) is a different server call and lives in
 * [ChatNewChatSheet]; this sheet only posts into the PM mailbox.
 *
 * The recipient field accepts comma/space separated usernames and the parsed list is shown as
 * removable chips, so the sheet represents multiple recipients instead of hiding them in a
 * string. Empty, duplicate and self-addressed lists are rejected before any request; the
 * connector still sends `target_recipients` as the comma-joined list and surfaces the server's
 * validation text in [ChatComposeDialog.error].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatComposePrivateMessageSheet(
    dialog: ChatComposeDialog,
    onEvent: (ChatListEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "写私信",
        subtitle = "收件人会收到一条 Discourse 私信主题",
        onDismiss = { onEvent(ChatListEvent.DismissCompose) },
        dismissContentDescription = "取消写私信",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatListEvent.DismissCompose) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !dialog.saving,
            )
            ThreadButton(
                onClick = { onEvent(ChatListEvent.SubmitCompose) },
                text = "发送",
                size = ThreadButtonSize.Compact,
                enabled = dialog.canSubmit,
                loading = dialog.saving,
            )
        },
        modifier = Modifier.testTag(CHAT_COMPOSE_SHEET_TAG),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s6, vertical = spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadTextField(
                value = dialog.recipients,
                onValueChange = { onEvent(ChatListEvent.ComposeRecipientsChanged(it)) },
                label = "收件人",
                placeholder = "用户名，多个用逗号或空格分隔",
                helper = "示例：alice, bob",
                enabled = !dialog.saving,
                contentDescription = "私信收件人",
            )
            if (dialog.recipientList.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(spacing.s1),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    dialog.recipientList.forEach { username ->
                        ThreadChip(
                            label = "@$username",
                            onClick = {
                                onEvent(ChatListEvent.ComposeRecipientRemoved(username))
                            },
                            onDismiss = {
                                onEvent(ChatListEvent.ComposeRecipientRemoved(username))
                            },
                            dismissContentDescription = "移除收件人 $username",
                        )
                    }
                }
            }
            when {
                dialog.duplicateRecipients.isNotEmpty() -> Text(
                    text = "收件人重复：${dialog.duplicateRecipients.joinToString("、")}",
                    style = ThreadTheme.typography.micro,
                    color = ThreadTheme.colors.danger,
                )

                dialog.selfRecipient != null -> Text(
                    text = "不能给自己发私信：${dialog.selfRecipient}",
                    style = ThreadTheme.typography.micro,
                    color = ThreadTheme.colors.danger,
                )
            }
            ThreadTextField(
                value = dialog.title,
                onValueChange = { onEvent(ChatListEvent.ComposeTitleChanged(it)) },
                label = "标题",
                placeholder = "私信主题",
                enabled = !dialog.saving,
                contentDescription = "私信标题",
            )
            ThreadTextField(
                value = dialog.body,
                onValueChange = { onEvent(ChatListEvent.ComposeBodyChanged(it)) },
                label = "内容",
                placeholder = "写点什么…",
                appearance = ThreadTextFieldAppearance.Composer,
                singleLine = false,
                enabled = !dialog.saving,
                error = dialog.error,
                contentDescription = "私信内容",
                fieldModifier = Modifier.heightIn(min = 120.dp, max = 240.dp),
            )
        }
    }
}
