package ai.saniou.thread.v2.thread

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
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.compose.ComposeAttachmentStatusV2
import ai.saniou.thread.v2.compose.ComposerPollEditorV2
import ai.saniou.thread.v2.compose.labelV2

@Composable
internal fun ComposerAttachmentChipsV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val composer = state.composer
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
                        text = ComposeAttachmentStatusV2.Failed.labelV2(),
                        style = typography.meta,
                        color = colors.danger,
                    )
                    ai.saniou.coreui.v2.primitives.ThreadButton(
                        onClick = { onEvent(ThreadEventV2.AttachmentRetried(index)) },
                        text = "重试",
                        variant = ai.saniou.coreui.v2.primitives.ThreadButtonVariant.Quiet,
                        size = ai.saniou.coreui.v2.primitives.ThreadButtonSize.Compact,
                        enabled = !composer.sending,
                    )
                }
                ThreadIconButton(
                    contentDescription = "移除附件",
                    onClick = { onEvent(ThreadEventV2.AttachmentRemoved(index)) },
                    enabled = !composer.sending,
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("×", style = typography.label, color = colors.inkMuted) }
            }
        }
    }
}

@Composable
internal fun ComposerOptionsRowV2(
    composer: ComposerStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ai.saniou.coreui.v2.primitives.ThreadChip(
            label = "添加水印",
            selected = composer.water,
            onClick = { onEvent(ThreadEventV2.ComposerWaterChanged(!composer.water)) },
        )
        ai.saniou.coreui.v2.primitives.ThreadTextField(
            value = composer.authorName,
            onValueChange = { onEvent(ThreadEventV2.ComposerAuthorChanged(it)) },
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

internal fun draftStatusLabel(status: DraftStatusV2): String = when (status) {
    DraftStatusV2.Idle -> ""
    DraftStatusV2.Saving -> "保存中…"
    DraftStatusV2.Saved -> "已保存 · 刚刚"
    DraftStatusV2.Failed -> "草稿保存失败"
}

/** Poll wiring for the reply dock: every edit rebuilds the composer's own poll value. */
@Composable
internal fun ComposerDockPollV2(
    composer: ComposerStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    enabled: Boolean,
) {
    val poll = composer.poll ?: return
    fun update(next: ai.saniou.thread.v2.compose.ComposePollV2) {
        onEvent(ThreadEventV2.ComposerPollChanged(next))
    }
    ComposerPollEditorV2(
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
        onRemove = { onEvent(ThreadEventV2.ComposerPollChanged(null)) },
        enabled = enabled,
        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
    )
}
