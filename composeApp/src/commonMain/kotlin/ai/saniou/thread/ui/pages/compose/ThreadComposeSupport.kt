package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.PostAttachment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Honest draft lifecycle; [Idle] paints nothing and is the first-composition state. */
internal sealed interface DraftStatus {
    data object Idle : DraftStatus
    data object Pending : DraftStatus
    data object Saving : DraftStatus

    /** A host-supplied draft was seeded into a still-blank editor. */
    data object Restored : DraftStatus
    data class Saved(val savedAtMs: Long) : DraftStatus
    data class Failed(val message: String) : DraftStatus

    /**
     * The topic was published but the stored copy could not be deleted. Painted as a real
     * failure: the draft is still in the store and must not look cleared.
     */
    data class CleanupFailed(val message: String) : DraftStatus
}

/**
 * Attachment chips plus the board's `+` tile.
 *
 * The tile is only present when the host really supplied a picker; the chip itself carries
 * the remove key. Duplicate/cancelled picks are handled by the page, not here, so this
 * composable stays a projection of [attachments].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AttachmentSection(
    attachments: List<PostAttachment>,
    pickerAvailable: Boolean,
    canAddMore: Boolean,
    picking: Boolean,
    enabled: Boolean,
    error: String?,
    info: String? = null,
    voiceAvailable: Boolean = false,
    recording: Boolean = false,
    recordingElapsedMs: Long = 0L,
    onToggleVoice: () -> Unit = {},
    onCancelVoice: () -> Unit = {},
    onAdd: () -> Unit,
    onRemove: (PostAttachment) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ThreadComposeTestTags.Attachments),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            attachments.forEach { attachment ->
                AttachmentChip(
                    attachment = attachment,
                    enabled = enabled,
                    onRemove = { onRemove(attachment) },
                )
            }
            if (pickerAvailable && canAddMore) {
                val interaction = remember { MutableInteractionSource() }
                val tileShape = RoundedCornerShape(radii.md)
                Box(
                    modifier = Modifier
                        .size(ThreadComposeLayout.AttachmentTile)
                        .clip(tileShape)
                        .background(colors.surfaceSunken)
                        .border(ThreadComposeLayout.HairlineWidth, colors.hairline, tileShape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled && !picking,
                            role = Role.Button,
                            onClick = onAdd,
                        )
                        .semantics { contentDescription = "添加附件" }
                        .testTag(ThreadComposeTestTags.AttachmentAdd),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = if (picking) "…" else "+",
                        style = typography.title.copy(
                            color = if (enabled) colors.inkMuted else colors.inkDisabled,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        if (voiceAvailable) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadButton(
                    text = if (recording) {
                        "停止录音 ${recordingElapsedMs / 1000}s"
                    } else {
                        "录音"
                    },
                    onClick = onToggleVoice,
                    size = ThreadButtonSize.Small,
                    variant = if (recording) ThreadButtonVariant.Danger else ThreadButtonVariant.Secondary,
                    enabled = enabled && !picking,
                )
                if (recording) {
                    ThreadButton(
                        text = "取消录音",
                        onClick = onCancelVoice,
                        size = ThreadButtonSize.Small,
                        variant = ThreadButtonVariant.Ghost,
                        enabled = enabled,
                    )
                }
            }
        }
        if (info != null) {
            BasicText(
                text = info,
                style = typography.meta.copy(color = colors.inkSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (error != null) {
            BasicText(
                text = error,
                style = typography.meta.copy(color = colors.danger),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One picked file: real name, real byte size, one hit-target remove key. */
@Composable
private fun AttachmentChip(
    attachment: PostAttachment,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceSunken)
            .padding(start = spacing.s12, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        BasicText(
            text = attachment.fileName,
            style = typography.meta.copy(color = colors.ink),
            modifier = Modifier.widthIn(max = ThreadComposeLayout.AttachmentNameMaxWidth),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            text = attachmentSizeLabel(attachment.bytes.size),
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
        )
        ThreadIconButton(
            contentDescription = "移除附件 ${attachment.fileName}",
            onClick = onRemove,
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
            enabled = enabled,
        ) {
            ThreadIcon(
                name = ThreadIconName.Close,
                size = ThreadLayout.iconSmall,
                tint = if (enabled) colors.inkMuted else colors.inkDisabled,
            )
        }
    }
}

/** Footer draft state. Idle reserves no space; a failure keeps the real exception sentence. */
@Composable
internal fun DraftStatusLabel(status: DraftStatus) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Box(modifier = Modifier.testTag(ThreadComposeTestTags.DraftStatus)) {
        when (status) {
            DraftStatus.Idle -> Unit
            DraftStatus.Pending -> BasicText(
                text = "草稿未保存",
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            DraftStatus.Saving -> BasicText(
                text = "正在保存草稿…",
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            DraftStatus.Restored -> BasicText(
                text = "已恢复保存的草稿",
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            is DraftStatus.Saved -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                DraftSavedGlyph(color = colors.success)
                BasicText(
                    text = "草稿已保存 · ${savedTimeLabel(status.savedAtMs)}",
                    style = typography.meta.copy(color = colors.success),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            is DraftStatus.Failed -> BasicText(
                text = "草稿保存失败：${status.message}",
                style = typography.meta.copy(color = colors.danger),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            is DraftStatus.CleanupFailed -> BasicText(
                text = "发布成功，但草稿未删除：${status.message}",
                style = typography.meta.copy(color = colors.danger),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 12dp line-art check; the success colour is the only tint. */
@Composable
private fun DraftSavedGlyph(color: Color) {
    Canvas(modifier = Modifier.size(ThreadLayout.iconSmall)) {
        val stroke = 2.dp.toPx()
        drawLine(
            color = color,
            start = Offset(size.width * 0.16f, size.height * 0.54f),
            end = Offset(size.width * 0.40f, size.height * 0.78f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.40f, size.height * 0.78f),
            end = Offset(size.width * 0.86f, size.height * 0.26f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Local wall-clock `HH:mm` of the real save, never a relative "刚刚". */
private fun savedTimeLabel(epochMs: Long): String {
    val local = Instant.fromEpochMilliseconds(epochMs)
        .toLocalDateTime(TimeZone.currentSystemDefault())
    return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}

/** Compact, real byte label for a picked file. */
private fun attachmentSizeLabel(bytes: Int): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> {
        val tenths = bytes.toLong() * 10L / (1024L * 1024L)
        "${tenths / 10L}.${tenths % 10L} MB"
    }
}

/**
 * Suspending calls from the host are untrusted: a thrown exception must become the same
 * inline error a `Result.failure` would, but cancellation has to keep propagating so a
 * debounced save does not paint a failure while the page is being torn down.
 */
internal suspend fun <T> runComposeValue(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (failure: Throwable) {
    Result.failure(failure)
}

internal suspend fun runSubmitStep(block: suspend () -> Result<Unit>): Result<Unit> = try {
    block()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (failure: Throwable) {
    Result.failure(failure)
}
