package ai.saniou.thread.feature.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.compose.ComposeAttachmentStatus
import ai.saniou.thread.feature.compose.ComposerPollEditor
import ai.saniou.thread.feature.compose.label

@Composable
internal fun ComposerAttachmentChips(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val composer = state.composer
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    if (composer.attachments.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth().testTag(COMPOSER_ATTACHMENTS_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        composer.attachments.forEachIndexed { index, chip ->
            Row(
                modifier = Modifier.heightIn(min = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadTag(text = chip.label)
                if (chip.failed) {
                    Text(
                        text = ComposeAttachmentStatus.Failed.label(),
                        style = typography.meta,
                        color = colors.danger,
                    )
                    ai.saniou.coreui.components.primitives.ThreadButton(
                        onClick = { onEvent(ThreadEvent.AttachmentRetried(index)) },
                        text = "重试",
                        variant = ai.saniou.coreui.components.primitives.ThreadButtonVariant.Quiet,
                        size = ai.saniou.coreui.components.primitives.ThreadButtonSize.Compact,
                        enabled = !composer.sending,
                    )
                }
                ThreadIconButton(
                    contentDescription = "移除附件",
                    onClick = { onEvent(ThreadEvent.AttachmentRemoved(index)) },
                    enabled = !composer.sending,
                    size = ThreadIconButtonSize.Compact,
                ) { Text("×", style = typography.label, color = colors.inkMuted) }
            }
        }
    }
}

@Composable
internal fun ComposerOptionsRow(
    composer: ComposerState,
    availability: ai.saniou.thread.feature.compose.ComposerToolAvailability,
    onEvent: (ThreadEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (availability.watermark) {
            ai.saniou.coreui.components.primitives.ThreadChip(
                label = "添加水印",
                selected = composer.water,
                onClick = { onEvent(ThreadEvent.ComposerWaterChanged(!composer.water)) },
            )
        }
        if (availability.originalImage) {
            ai.saniou.coreui.components.primitives.ThreadChip(
                label = "原图",
                selected = composer.original,
                onClick = { onEvent(ThreadEvent.ComposerOriginalChanged(!composer.original)) },
            )
        }
        if (availability.whisper) {
            ai.saniou.coreui.components.primitives.ThreadChip(
                label = "悄悄话",
                selected = composer.whisper,
                onClick = { onEvent(ThreadEvent.ComposerWhisperChanged(!composer.whisper)) },
            )
        }
        if (availability.author) {
            ai.saniou.coreui.components.primitives.ThreadTextField(
                value = composer.authorName,
                onValueChange = { onEvent(ThreadEvent.ComposerAuthorChanged(it)) },
                placeholder = "作者（可选）",
                singleLine = true,
                maxLength = 40,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "留空用当前账号",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

internal fun draftStatusLabel(status: DraftStatus): String = when (status) {
    DraftStatus.Idle -> ""
    DraftStatus.Saving -> "保存中…"
    DraftStatus.Saved -> "已保存 · 刚刚"
    DraftStatus.Failed -> "草稿保存失败"
}

/** Poll wiring for the reply dock: every edit rebuilds the composer's own poll value. */
@Composable
internal fun ComposerDockPoll(
    composer: ComposerState,
    onEvent: (ThreadEvent) -> Unit,
    enabled: Boolean,
) {
    val poll = composer.poll ?: return
    fun update(next: ai.saniou.thread.feature.compose.ComposePoll) {
        onEvent(ThreadEvent.ComposerPollChanged(next))
    }
    ComposerPollEditor(
        poll = poll,
        onQuestionChanged = { update(poll.copy(question = it)) },
        onOptionChanged = { index, text ->
            val options = poll.options.toMutableList().apply {
                if (index in indices) set(index, text)
            }
            update(poll.copy(options = options))
        },
        onOptionAdded = { update(poll.copy(options = poll.options + "")) },
        onOptionRemoved = { index ->
            if (poll.options.size > 2) {
                update(poll.copy(options = poll.options.filterIndexed { position, _ -> position != index }))
            }
        },
        onMultipleChanged = {
            update(
                if (it) poll.copy(multiple = true)
                else poll.copy(multiple = false, minSelections = null, maxSelections = null),
            )
        },
        onDurationChanged = { update(poll.copy(durationDays = it)) },
        onMinChanged = { update(poll.copy(minSelections = it)) },
        onMaxChanged = { update(poll.copy(maxSelections = it)) },
        onChartChanged = { update(poll.copy(chartType = it)) },
        onRemove = { onEvent(ThreadEvent.ComposerPollChanged(null)) },
        enabled = enabled,
        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
    )
}
