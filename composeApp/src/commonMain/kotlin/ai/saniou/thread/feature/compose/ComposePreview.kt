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
import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * Rendered preview of the current draft.
 *
 * The body goes through [ThreadRichBody] — the exact composable and
 * [ai.saniou.coreui.components.content.BodyMarkup] parser the thread reading surface uses —
 * so the preview is a real render (headings, emphasis, lists, links, quotes), not a
 * second `Text` of the editor buffer. Title, every attachment and the poll mirror what
 * the reader will see; nothing here can submit.
 */
@Composable
internal fun ComposePreview(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(COMPOSE_PREVIEW_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        if (state.title.isNotBlank()) {
            Text(
                text = state.title,
                style = typography.threadTitle,
                color = colors.ink,
            )
        }
        if (state.body.isBlank()) {
            Text(
                text = "还没有正文可预览。",
                style = typography.meta,
                color = colors.inkMuted,
            )
        } else {
            ThreadRichBody(
                source = state.body,
                style = typography.postBody,
                color = colors.ink,
            )
        }
        if (state.attachments.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                Text(
                    text = state.attachmentSummaryLabel ?: "",
                    style = typography.label,
                    color = colors.ink,
                )
                state.attachments.forEach { chip ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        ThreadTag(text = chip.label)
                    }
                }
                Text(
                    text = "附件会按顺序随主题一起发布",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
        state.poll?.let { poll ->
            ComposePollPreview(poll = poll, onRemove = {
                onEvent(ComposeEvent.TogglePoll)
            })
        }
    }
}

@Composable
private fun ComposePollPreview(
    poll: ComposePoll,
    onRemove: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceSunken,
        shape = ThreadTheme.radii.smShape,
    ) {
        Column(
            modifier = Modifier.padding(spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = poll.question.ifBlank { "投票" },
                style = typography.label,
                color = colors.ink,
            )
            poll.options.forEach { option ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Text(
                        text = if (poll.multiple) "☐" else "○",
                        style = typography.label,
                        color = colors.inkMuted,
                    )
                    Text(
                        text = option.ifBlank { "（空选项）" },
                        style = typography.uiBody,
                        color = colors.ink,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = buildString {
                        append(if (poll.multiple) "多选" else "单选")
                        append(" · ")
                        append(poll.durationDays?.let { "$it 天" } ?: "不限期")
                    },
                    style = typography.meta,
                    color = colors.inkMuted,
                    modifier = Modifier.weight(1f),
                )
                // A real button: preview can remove the poll without leaving preview.
                ThreadButton(
                    onClick = onRemove,
                    text = "移除投票",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}
