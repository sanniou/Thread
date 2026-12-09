package ai.saniou.thread.feature.compose

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * Capability-gated poll section for the new-topic page.
 *
 * The builder itself is [ComposerPollEditor], shared with the reply dock; this wrapper only
 * decides whether the section exists for the selected source and maps the page events.
 * A persisted poll that no longer matches the source is surfaced as an explicit notice
 * instead of being dropped silently.
 */
@Composable
internal fun ComposePollSection(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
            onClick = { onEvent(ComposeEvent.TogglePoll) },
            text = "添加投票",
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            enabled = !state.submitting,
        )
        return
    }

    ComposerPollEditor(
        poll = poll,
        onQuestionChanged = { onEvent(ComposeEvent.PollQuestionChanged(it)) },
        onOptionChanged = { index, text -> onEvent(ComposeEvent.PollOptionChanged(index, text)) },
        onOptionAdded = { onEvent(ComposeEvent.PollOptionAdded) },
        onOptionRemoved = { onEvent(ComposeEvent.PollOptionRemoved(it)) },
        onMultipleChanged = { onEvent(ComposeEvent.PollMultipleChoiceChanged(it)) },
        onDurationChanged = { onEvent(ComposeEvent.PollDurationChanged(it)) },
        onMinChanged = { onEvent(ComposeEvent.PollMinChanged(it)) },
        onMaxChanged = { onEvent(ComposeEvent.PollMaxChanged(it)) },
        onChartChanged = { onEvent(ComposeEvent.PollChartChanged(it)) },
        onRemove = { onEvent(ComposeEvent.TogglePoll) },
        enabled = !state.submitting,
        validation = state.validation.poll,
        modifier = Modifier.padding(top = spacing.s1),
    )
}
