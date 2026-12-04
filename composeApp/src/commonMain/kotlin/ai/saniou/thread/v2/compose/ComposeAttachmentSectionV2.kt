package ai.saniou.thread.v2.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** Stable tag for one attachment chip; tests and hosts address a file by list position. */
internal fun composeAttachmentTagV2(index: Int): String = "v2-compose-attachment-$index"

/**
 * The real attachment list: one chip per file with its own name, size and upload status,
 * a per-file remove action, and a retry action for a file the last attempt failed on.
 * A failed file keeps its chip and blocks submit ([ComposeStateV2.canSubmit]) instead of
 * being dropped from the post.
 */
@Composable
internal fun ComposeAttachmentListV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.attachments.isEmpty()) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val statuses = state.attachmentStatuses

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(COMPOSE_ATTACHMENT_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        state.attachments.forEachIndexed { index, chip ->
            val status = statuses.getOrNull(index) ?: ComposeAttachmentStatusV2.Ready
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(composeAttachmentTagV2(index)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadTag(text = chip.label)
                Text(
                    text = status.labelV2(),
                    style = typography.meta,
                    color = when (status) {
                        ComposeAttachmentStatusV2.Failed -> colors.danger
                        ComposeAttachmentStatusV2.Uploaded -> colors.inkMuted
                        else -> colors.inkSecondary
                    },
                )
                if (status == ComposeAttachmentStatusV2.Failed) {
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.AttachmentRetried(index)) },
                        text = "重试",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        enabled = !state.submitting,
                    )
                }
                ThreadIconButton(
                    contentDescription = "移除附件 ${chip.attachment.fileName}",
                    onClick = { onEvent(ComposeEventV2.AttachmentRemoved(index)) },
                    enabled = !state.submitting,
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("×", style = typography.label, color = colors.inkMuted) }
            }
        }
        state.attachmentNotice?.let { notice ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = notice,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = { onEvent(ComposeEventV2.AttachmentNoticeDismissed) },
                    text = "知道了",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

internal fun ComposeAttachmentStatusV2.labelV2(): String = when (this) {
    ComposeAttachmentStatusV2.Ready -> "待上传"
    ComposeAttachmentStatusV2.Queued -> "排队中"
    ComposeAttachmentStatusV2.Uploading -> "上传中"
    ComposeAttachmentStatusV2.Uploaded -> "已上传"
    ComposeAttachmentStatusV2.Failed -> "上传失败"
}

/**
 * A stored draft the composer found on open. Nothing is restored silently: the user
 * chooses 恢复 or 丢弃, and typing first dismisses the prompt without touching the form.
 */
@Composable
internal fun ComposeDraftPromptV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = state.pendingDraft ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(COMPOSE_DRAFT_PROMPT_TAG),
        color = colors.surfaceSunken,
        shape = ThreadThemeV2.radii.smShape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = "发现未发布的草稿",
                style = typography.label,
                color = colors.ink,
            )
            Text(
                text = buildString {
                    draft.title.takeIf(String::isNotBlank)?.let { append(it).append(" · ") }
                    val body = draft.body.trim()
                    append(if (body.isEmpty()) "（无正文）" else body.take(80))
                    if (draft.attachments.isNotEmpty()) {
                        append(" · ")
                        append("${draft.attachments.size} 个附件")
                    }
                    if (draft.poll != null) append(" · 含投票")
                },
                style = typography.meta,
                color = colors.inkSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = { onEvent(ComposeEventV2.DraftRestoreDeclined) },
                    text = "丢弃",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !state.submitting,
                )
                ThreadButton(
                    onClick = { onEvent(ComposeEventV2.DraftRestoreAccepted) },
                    text = "恢复",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = !state.submitting,
                )
            }
            Text(
                text = "继续输入会保留当前内容，这条草稿将被覆盖。",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}
