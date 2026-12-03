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
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.forum.PostPollDraft

/**
 * Capability-gated poll builder for new topics.
 *
 * The builder is absent for sources without `supportsPollCreation`; a persisted poll
 * that no longer matches the source is surfaced as an explicit unsupported notice
 * instead of being dropped silently. Validation lives in the reducer, so the page
 * only renders [ComposeValidationV2.poll].
 */
@Composable
internal fun ComposePollSectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    if (!state.supportsPollCreation) {
        if (state.pollUnsupported) {
            Text(
                text = "当前来源不支持创建投票，发布前请移除投票。",
                style = typography.meta,
                color = colors.danger,
            )
        }
        return
    }

    val poll = state.poll
    if (poll == null) {
        ThreadButton(
            onClick = { onEvent(ComposeEventV2.TogglePoll) },
            text = "添加投票",
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            enabled = !state.submitting,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(COMPOSE_POLL_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadSectionHeader(
            title = "投票",
            count = "${poll.options.size}/${PostPollDraft.MAX_OPTIONS}",
            action = {
                ThreadIconButton(
                    contentDescription = "移除投票",
                    onClick = { onEvent(ComposeEventV2.TogglePoll) },
                    enabled = !state.submitting,
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("×", style = typography.label, color = colors.inkMuted) }
            },
        )
        ThreadTextField(
            value = poll.question,
            onValueChange = { onEvent(ComposeEventV2.PollQuestionChanged(it)) },
            label = "投票问题",
            placeholder = "想问大家什么？",
            enabled = !state.submitting,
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
                    onValueChange = {
                        onEvent(ComposeEventV2.PollOptionChanged(index, it))
                    },
                    placeholder = "选项 ${index + 1}",
                    enabled = !state.submitting,
                    maxLength = 200,
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag(composePollOptionTagV2(index)),
                )
                if (poll.canRemoveOption) {
                    ThreadIconButton(
                        contentDescription = "删除选项 ${index + 1}",
                        onClick = { onEvent(ComposeEventV2.PollOptionRemoved(index)) },
                        enabled = !state.submitting,
                        size = ThreadIconButtonSizeV2.Compact,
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
                onClick = { onEvent(ComposeEventV2.PollOptionAdded) },
                text = "添加选项",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !state.submitting && poll.canAddOption,
            )
            ThreadChip(
                label = "多选",
                selected = poll.multiple,
                onClick = {
                    onEvent(ComposeEventV2.PollMultipleChoiceChanged(!poll.multiple))
                },
            )
        }
        ThreadTextField(
            value = poll.durationDays?.toString().orEmpty(),
            onValueChange = { text ->
                val days = text.filter(Char::isDigit).take(3).toIntOrNull()
                onEvent(ComposeEventV2.PollDurationChanged(days))
            },
            label = "持续天数（可选）",
            helper = "1–${PostPollDraft.MAX_DURATION_DAYS} 天，留空表示不限期",
            enabled = !state.submitting,
            maxLength = 3,
            fieldModifier = Modifier.testTag(COMPOSE_POLL_DURATION_TAG),
        )
        if (state.validation.poll != null) {
            Text(
                text = state.validation.poll,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s1),
            )
        }
    }
}
