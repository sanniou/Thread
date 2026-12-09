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
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostPollDraft

/**
 * The poll builder body, shared by the new-topic page and the reply dock.
 *
 * Stateless on purpose: the page owns [ComposePoll] and supplies one callback per field, so
 * the builder renders the same in a reply where the poll lives in a different state object.
 * `min`/`max` are only offered for a multiple-choice poll (the server ignores them on a
 * single-choice one) and the chart/chart/close fields are always visible.
 */
@Composable
fun ComposerPollEditor(
    poll: ComposePoll,
    onQuestionChanged: (String) -> Unit,
    onOptionChanged: (Int, String) -> Unit,
    onOptionAdded: () -> Unit,
    onOptionRemoved: (Int) -> Unit,
    onMultipleChanged: (Boolean) -> Unit,
    onDurationChanged: (Int?) -> Unit,
    onMinChanged: (Int?) -> Unit,
    onMaxChanged: (Int?) -> Unit,
    onChartChanged: (PollChartType) -> Unit,
    onRemove: (() -> Unit)? = null,
    enabled: Boolean = true,
    validation: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(COMPOSE_POLL_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadSectionHeader(
            title = "投票",
            count = "${poll.options.size}/${PostPollDraft.MAX_OPTIONS}",
            action = if (onRemove != null) {
                {
                    ThreadIconButton(
                        contentDescription = "移除投票",
                        onClick = onRemove,
                        enabled = enabled,
                        size = ThreadIconButtonSize.Compact,
                    ) { Text("×", style = typography.label, color = colors.inkMuted) }
                }
            } else {
                null
            },
        )
        ThreadTextField(
            value = poll.question,
            onValueChange = onQuestionChanged,
            label = "投票问题",
            placeholder = "想问大家什么？",
            enabled = enabled,
            maxLength = 200,
            fieldModifier = Modifier.testTag(COMPOSE_POLL_QUESTION_TAG),
        )
        poll.options.forEachIndexed { index, option ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = "${index + 1}.",
                    style = typography.numeric,
                    color = colors.inkMuted,
                )
                ThreadTextField(
                    value = option,
                    onValueChange = { onOptionChanged(index, it) },
                    placeholder = "选项 ${index + 1}",
                    enabled = enabled,
                    maxLength = 200,
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag(composePollOptionTag(index)),
                )
                if (poll.canRemoveOption) {
                    ThreadIconButton(
                        contentDescription = "删除选项 ${index + 1}",
                        onClick = { onOptionRemoved(index) },
                        enabled = enabled,
                        size = ThreadIconButtonSize.Compact,
                    ) { Text("−", style = typography.label, color = colors.inkMuted) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = onOptionAdded,
                text = "添加选项",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = enabled && poll.canAddOption,
            )
            ThreadChip(
                label = "多选",
                selected = poll.multiple,
                onClick = { onMultipleChanged(!poll.multiple) },
                enabled = enabled,
            )
        }
        if (poll.multiple) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                NumberField(
                    label = "最少选",
                    value = poll.minSelections,
                    enabled = enabled,
                    tag = COMPOSE_POLL_MIN_TAG,
                    onChange = onMinChanged,
                    modifier = Modifier.weight(1f),
                )
                NumberField(
                    label = "最多选",
                    value = poll.maxSelections,
                    enabled = enabled,
                    tag = COMPOSE_POLL_MAX_TAG,
                    onChange = onMaxChanged,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        ThreadTextField(
            value = poll.durationDays?.toString().orEmpty(),
            onValueChange = { text ->
                onDurationChanged(text.filter(Char::isDigit).take(3).toIntOrNull())
            },
            label = "持续天数（可选）",
            helper = "1–${PostPollDraft.MAX_DURATION_DAYS} 天，留空表示不限期",
            enabled = enabled,
            maxLength = 3,
            fieldModifier = Modifier.testTag(COMPOSE_POLL_DURATION_TAG),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = "图表",
                style = typography.meta,
                color = colors.inkMuted,
            )
            PollChartType.entries.forEach { chart ->
                ThreadChip(
                    label = chart.label(),
                    // The server's default is a bar chart; null renders as that default
                    // without forcing the source to carry an explicit choice.
                    selected = (poll.chartType ?: PollChartType.Bar) == chart,
                    onClick = { onChartChanged(chart) },
                    enabled = enabled,
                )
            }
        }
        if (validation != null) {
            Text(
                text = validation,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s1),
            )
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: Int?,
    enabled: Boolean,
    tag: String,
    onChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadTextField(
        value = value?.toString().orEmpty(),
        onValueChange = { text -> onChange(text.filter(Char::isDigit).take(2).toIntOrNull()) },
        label = label,
        placeholder = "不限",
        enabled = enabled,
        maxLength = 2,
        modifier = modifier,
        fieldModifier = Modifier.testTag(tag),
    )
}

internal fun PollChartType.label(): String = when (this) {
    PollChartType.Bar -> "柱状"
    PollChartType.Pie -> "饼图"
    PollChartType.Donut -> "环形"
}

internal const val COMPOSE_POLL_MIN_TAG = "thread-compose-poll-min"
internal const val COMPOSE_POLL_MAX_TAG = "thread-compose-poll-max"
