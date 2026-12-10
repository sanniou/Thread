package ai.saniou.thread.feature.compose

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
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme

/** Stable tag for one attachment chip; tests and hosts address a file by list position. */
internal fun composeAttachmentTag(index: Int): String = "thread-compose-attachment-$index"

/**
 * The real attachment list: one chip per file with its own name, size and upload status,
 * a per-file remove action, and a retry action for a file the last attempt failed on.
 * A failed file keeps its chip and blocks submit ([ComposeState.canSubmit]) instead of
 * being dropped from the post.
 */
@Composable
internal fun ComposeAttachmentList(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.attachments.isEmpty()) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val statuses = state.attachmentStatuses

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(COMPOSE_ATTACHMENT_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        state.attachments.forEachIndexed { index, chip ->
            val status = statuses.getOrNull(index) ?: ComposeAttachmentStatus.Ready
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(composeAttachmentTag(index)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadTag(text = chip.label)
                Text(
                    text = status.label(),
                    style = typography.meta,
                    color = when (status) {
                        ComposeAttachmentStatus.Failed -> colors.danger
                        ComposeAttachmentStatus.Uploaded -> colors.inkMuted
                        else -> colors.inkSecondary
                    },
                )
                if (status == ComposeAttachmentStatus.Failed) {
                    ThreadButton(
                        onClick = { onEvent(ComposeEvent.AttachmentRetried(index)) },
                        text = "重试",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        enabled = !state.submitting,
                    )
                }
                ThreadIconButton(
                    contentDescription = "移除附件 ${chip.attachment.fileName}",
                    onClick = { onEvent(ComposeEvent.AttachmentRemoved(index)) },
                    enabled = !state.submitting,
                    size = ThreadIconButtonSize.Compact,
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
                    onClick = { onEvent(ComposeEvent.AttachmentNoticeDismissed) },
                    text = "知道了",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

internal fun ComposeAttachmentStatus.label(): String = when (this) {
    ComposeAttachmentStatus.Ready -> "待上传"
    ComposeAttachmentStatus.Queued -> "排队中"
    ComposeAttachmentStatus.Uploading -> "上传中"
    ComposeAttachmentStatus.Uploaded -> "已上传"
    ComposeAttachmentStatus.Failed -> "上传失败"
}

/**
 * A stored draft the composer found on open. Nothing is restored silently: the user
 * chooses 恢复 or 丢弃, and typing first dismisses the prompt without touching the form.
 */
@Composable
internal fun ComposeDraftPrompt(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = state.pendingDraft ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(COMPOSE_DRAFT_PROMPT_TAG),
        color = colors.surfaceSunken,
        shape = ThreadTheme.radii.smShape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = when (state.pendingDraftOrigin) {
                    ComposeDraftOrigin.Server -> "发现服务器上的未发布草稿"
                    ComposeDraftOrigin.Merged -> "发现草稿（已合并服务器与本机内容）"
                    else -> "发现未发布的草稿"
                },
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
                    onClick = { onEvent(ComposeEvent.DraftRestoreDeclined) },
                    text = "丢弃",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !state.submitting,
                )
                ThreadButton(
                    onClick = { onEvent(ComposeEvent.DraftRestoreAccepted) },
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
