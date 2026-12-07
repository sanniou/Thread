package ai.saniou.thread.v2.compose

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * Capability-gated poll section for the new-topic page.
 *
 * The builder itself is [ComposerPollEditorV2], shared with the reply dock; this wrapper only
 * decides whether the section exists for the selected source and maps the page events.
 * A persisted poll that no longer matches the source is surfaced as an explicit notice
 * instead of being dropped silently.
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

    ComposerPollEditorV2(
        poll = poll,
        onQuestionChanged = { onEvent(ComposeEventV2.PollQuestionChanged(it)) },
        onOptionChanged = { index, text -> onEvent(ComposeEventV2.PollOptionChanged(index, text)) },
        onOptionAdded = { onEvent(ComposeEventV2.PollOptionAdded) },
        onOptionRemoved = { onEvent(ComposeEventV2.PollOptionRemoved(it)) },
        onMultipleChanged = { onEvent(ComposeEventV2.PollMultipleChoiceChanged(it)) },
        onDurationChanged = { onEvent(ComposeEventV2.PollDurationChanged(it)) },
        onMinChanged = { onEvent(ComposeEventV2.PollMinChanged(it)) },
        onMaxChanged = { onEvent(ComposeEventV2.PollMaxChanged(it)) },
        onChartChanged = { onEvent(ComposeEventV2.PollChartChanged(it)) },
        onRemove = { onEvent(ComposeEventV2.TogglePoll) },
        enabled = !state.submitting,
        validation = state.validation.poll,
        modifier = Modifier.padding(top = spacing.s1),
    )
}
