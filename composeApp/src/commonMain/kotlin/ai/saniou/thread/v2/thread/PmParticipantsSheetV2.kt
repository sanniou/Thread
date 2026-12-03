package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
fun PmParticipantsSheetV2(
    state: PmParticipantsStateV2,
    onEvent: (PmParticipantsEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "会话参与者",
        subtitle = "参与者来自私信的真实收件人列表；移除后对方将不再收到这条私信。",
        onDismiss = { onEvent(PmParticipantsEventV2.Close) },
        dismissContentDescription = "关闭参与者",
        actions = {
            ThreadButton(
                onClick = { onEvent(PmParticipantsEventV2.Reload) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !state.loading,
            )
            ThreadButton(
                onClick = { onEvent(PmParticipantsEventV2.Close) },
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
                    style = ThreadThemeV2.typography.meta,
                    color = colors.accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.s2)
                        .background(
                            colors.accentSoft,
                            RoundedCornerShape(ThreadThemeV2.radii.sm),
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
                    onValueChange = { onEvent(PmParticipantsEventV2.QueryChanged(it)) },
                    modifier = Modifier.weight(1f).testTag(PM_PARTICIPANT_FIELD_TAG),
                    placeholder = "输入用户名邀请",
                    singleLine = true,
                    contentDescription = "要邀请的用户名",
                    fieldModifier = Modifier.fillMaxWidth(),
                )
                ThreadButton(
                    onClick = { onEvent(PmParticipantsEventV2.SubmitAdd) },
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
                    style = ThreadThemeV2.typography.meta,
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
                    style = ThreadThemeV2.typography.meta,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                state.participants.isEmpty() -> Text(
                    text = "来源没有返回参与者。",
                    style = ThreadThemeV2.typography.uiBody,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )

                else -> Column {
                    state.participants.forEach { participant ->
                        PmParticipantRowV2(
                            participant = participant,
                            removing = state.removing &&
                                state.confirmRemove == participant.username,
                            onRemove = {
                                onEvent(PmParticipantsEventV2.RequestRemove(participant.username))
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
                            RoundedCornerShape(ThreadThemeV2.radii.sm),
                        )
                        .padding(spacing.s3),
                ) {
                    Text(
                        text = "将 @${target.username} 从这条私信移除？",
                        style = ThreadThemeV2.typography.meta,
                        color = colors.danger,
                    )
                    state.removeError?.let { message ->
                        Text(
                            text = message,
                            style = ThreadThemeV2.typography.micro,
                            color = colors.danger,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        modifier = Modifier.padding(top = spacing.s2),
                    ) {
                        ThreadButton(
                            onClick = { onEvent(PmParticipantsEventV2.CancelRemove) },
                            text = "取消",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                            enabled = !state.removing,
                        )
                        ThreadButton(
                            onClick = { onEvent(PmParticipantsEventV2.ConfirmRemove) },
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
private fun PmParticipantRowV2(
    participant: PmParticipantV2,
    removing: Boolean,
    onRemove: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadAvatar(
            name = participant.displayName,
            size = ThreadAvatarSizeV2.Sm,
            contentDescription = null,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = participant.displayName,
                style = ThreadThemeV2.typography.label,
                color = ThreadThemeV2.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${participant.username}",
                style = ThreadThemeV2.typography.micro,
                color = ThreadThemeV2.colors.inkMuted,
                maxLines = 1,
            )
        }
        ThreadIconButton(
            contentDescription = "移除参与者 ${participant.username}",
            onClick = onRemove,
            enabled = !removing,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = ThreadThemeV2.typography.sectionTitle)
        }
    }
}
