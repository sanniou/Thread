package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadChipRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHAT_FLAG_SHEET_TAG = "chat-flag-sheet"

/**
 * Flag a chat message.
 *
 * Reasons are the site's real `/post_action_types.json` taxonomy, restricted to the name keys
 * the message's own `available_flags` reported (the reference does the same:
 * `CFluxDo/lib/pages/chat/chat_flag_sheet.dart:73-86`). No default selection: a stray tap on
 * submit must not send a reason the reader never chose. A server rejection (403/429 etc.) stays in
 * the sheet verbatim.
 */
@Composable
internal fun ChatFlagSheet(
    message: ChatMessage,
    dialog: ChatFlagDialogState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val allowed = message.availableFlagKeys.toSet()
    val reasons = dialog.reasons.filter { it.nameKey in allowed }
    val selected = reasons.firstOrNull { it.id == dialog.selectedReasonId }
    val messageMissing = selected?.requireMessage == true && dialog.note.isBlank()
    ThreadSheetScaffold(
        title = "举报消息",
        subtitle = message.authorName.ifBlank { "这条消息" },
        onDismiss = { onEvent(ChatConversationEvent.CloseFlag) },
        dismissContentDescription = "取消举报",
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.CloseFlag) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !dialog.submitting,
            )
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.SubmitFlag) },
                text = "提交举报",
                size = ThreadButtonSize.Compact,
                loading = dialog.submitting,
                enabled = selected != null && !messageMissing && !dialog.submitting,
            )
        },
        modifier = Modifier.testTag(CHAT_FLAG_SHEET_TAG),
    ) {
        when {
            dialog.loading && reasons.isEmpty() -> Row(
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "正在读取举报理由…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }

            dialog.loadError != null -> Column(
                Modifier.fillMaxWidth().padding(horizontal = spacing.s5, vertical = spacing.s3),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(dialog.loadError, style = typography.meta, color = colors.danger)
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.OpenFlag(message.id)) },
                    text = "重试",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                )
            }

            reasons.isEmpty() -> Text(
                text = "服务器没有为这条消息提供可用的举报理由。",
                style = typography.uiBody,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s6, vertical = spacing.s4),
            )

            else -> Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s5),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = "举报理由",
                    style = typography.uiBody,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(top = spacing.s2),
                )
                ThreadChipRow {
                    reasons.forEach { reason ->
                        ThreadChip(
                            label = reason.label,
                            onClick = {
                                onEvent(ChatConversationEvent.FlagReasonSelected(reason.id))
                            },
                            selected = reason.id == dialog.selectedReasonId,
                        )
                    }
                }
                ThreadTextField(
                    value = dialog.note,
                    onValueChange = { onEvent(ChatConversationEvent.FlagNoteChanged(it)) },
                    label = if (selected?.requireMessage == true) "补充说明（必填）" else "补充说明（可选）",
                    placeholder = "给管理员的说明",
                    appearance = ThreadTextFieldAppearance.Composer,
                    singleLine = false,
                    enabled = !dialog.submitting,
                    fieldModifier = Modifier.heightIn(min = 84.dp, max = 160.dp),
                    contentDescription = "举报补充说明",
                )
                dialog.error?.let { error ->
                    Text(
                        text = error,
                        style = typography.meta,
                        color = colors.danger,
                        modifier = Modifier.padding(bottom = spacing.s2),
                    )
                }
                Box(Modifier.padding(bottom = spacing.s3))
            }
        }
        if (dialog.loadError == null && reasons.isEmpty() && !dialog.loading) {
            Text(
                text = "服务端给出的可用理由为空，因此无法提交。",
                style = typography.micro,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s6, vertical = spacing.s2),
            )
        }
    }
}
