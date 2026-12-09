package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

internal const val PM_PARTICIPANTS_SHEET_TAG = "pm-participants-sheet"
internal const val PM_PARTICIPANT_FIELD_TAG = "pm-participant-field"
internal const val PM_PARTICIPANT_ADD_TAG = "pm-participant-add"

/**
 * Recipient management for one private-message topic.
 *
 * Rows come from the server's `allowed_users`; add/remove only call the connector, and
 * the list is re-read afterwards. Nothing is removed optimistically, so a failed call
 * leaves the real participant visible with an error.
 */
@Composable
fun PmParticipantsSheet(
    state: PmParticipantsState,
    onEvent: (PmParticipantsEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "会话参与者",
        subtitle = "参与者来自私信的真实收件人列表；移除后对方将不再收到这条私信。",
        onDismiss = { onEvent(PmParticipantsEvent.Close) },
        dismissContentDescription = "关闭参与者",
        actions = {
            ThreadButton(
                onClick = { onEvent(PmParticipantsEvent.Reload) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !state.loading,
            )
            ThreadButton(
                onClick = { onEvent(PmParticipantsEvent.Close) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5)
                .testTag(PM_PARTICIPANTS_SHEET_TAG),
        ) {
            state.banner?.let { message ->
                Text(
                    text = message,
                    style = ThreadTheme.typography.meta,
                    color = colors.accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.s2)
                        .background(
                            colors.accentSoft,
                            RoundedCornerShape(ThreadTheme.radii.sm),
                        )
                        .padding(horizontal = spacing.s3, vertical = spacing.s2),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                modifier = Modifier.padding(vertical = spacing.s3),
            ) {
                ThreadTextField(
                    value = state.query,
                    onValueChange = { onEvent(PmParticipantsEvent.QueryChanged(it)) },
                    modifier = Modifier.weight(1f).testTag(PM_PARTICIPANT_FIELD_TAG),
                    placeholder = "输入用户名邀请",
                    singleLine = true,
                    contentDescription = "要邀请的用户名",
                    fieldModifier = Modifier.fillMaxWidth(),
                )
                ThreadButton(
                    onClick = { onEvent(PmParticipantsEvent.SubmitAdd) },
                    text = "邀请",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = state.canAdd,
                    loading = state.adding,
                    modifier = Modifier.testTag(PM_PARTICIPANT_ADD_TAG),
                )
            }
            state.addError?.let { message ->
                Text(
                    text = message,
                    style = ThreadTheme.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(bottom = spacing.s2),
                )
            }
            ThreadDivider()
            when {
                state.loading && state.participants.isEmpty() -> Box(
                    Modifier.fillMaxWidth().padding(spacing.s6),
                    contentAlignment = Alignment.Center,
                ) { ThreadSpinner() }

                state.error != null -> Text(
                    text = state.error,
                    style = ThreadTheme.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                state.participants.isEmpty() -> Text(
                    text = "来源没有返回参与者。",
                    style = ThreadTheme.typography.uiBody,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                else -> Column {
                    state.participants.forEach { participant ->
                        PmParticipantRow(
                            participant = participant,
                            removing = state.removing &&
                                state.confirmRemove == participant.username,
                            onRemove = {
                                onEvent(PmParticipantsEvent.RequestRemove(participant.username))
                            },
                        )
                    }
                }
            }
            state.pendingRemove?.let { target ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.s3)
                        .background(
                            colors.dangerSoft,
                            RoundedCornerShape(ThreadTheme.radii.sm),
                        )
                        .padding(spacing.s3),
                ) {
                    Text(
                        text = "将 @${target.username} 从这条私信移除？",
                        style = ThreadTheme.typography.meta,
                        color = colors.danger,
                    )
                    state.removeError?.let { message ->
                        Text(
                            text = message,
                            style = ThreadTheme.typography.micro,
                            color = colors.danger,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        modifier = Modifier.padding(top = spacing.s2),
                    ) {
                        ThreadButton(
                            onClick = { onEvent(PmParticipantsEvent.CancelRemove) },
                            text = "取消",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                            enabled = !state.removing,
                        )
                        ThreadButton(
                            onClick = { onEvent(PmParticipantsEvent.ConfirmRemove) },
                            text = "移除",
                            variant = ThreadButtonVariant.Destructive,
                            size = ThreadButtonSize.Compact,
                            loading = state.removing,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PmParticipantRow(
    participant: PmParticipant,
    removing: Boolean,
    onRemove: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadAvatar(
            name = participant.displayName,
            size = ThreadAvatarSize.Sm,
            contentDescription = null,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = participant.displayName,
                style = ThreadTheme.typography.label,
                color = ThreadTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${participant.username}",
                style = ThreadTheme.typography.micro,
                color = ThreadTheme.colors.inkMuted,
                maxLines = 1,
            )
        }
        ThreadIconButton(
            contentDescription = "移除参与者 ${participant.username}",
            onClick = onRemove,
            enabled = !removing,
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("×", style = ThreadTheme.typography.sectionTitle)
        }
    }
}
