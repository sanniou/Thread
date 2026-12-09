package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * C26 poll block: the real server poll, one row per option.
 *
 * Everything rendered here comes from the server payload: option labels, vote counts, the
 * reader's own digests and the closed/multi-select flags. Percentages arrive from the vote
 * response; when the server withholds results (`resultsVisible == false`) no bar and no percent
 * are drawn — the reader still sees which options they picked.
 *
 * [onToggle] only changes the local selection; [onSubmit] sends it. The block is read-only when
 * the source cannot vote (`supportsPollVoting`), and closed polls never show a submit button.
 */
@Composable
internal fun PollBlock(
    poll: ThreadPoll,
    selection: Set<String>,
    canVote: Boolean,
    submitting: Boolean,
    onToggle: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val interactive = canVote && !poll.closed && !submitting
    val changed = selection != poll.votedOptionIds

    ThreadSurface(
        modifier = Modifier.fillMaxWidth().testTag("poll-block"),
        color = colors.surfaceSunken,
        shape = ThreadTheme.radii.smShape,
    ) {
        Column(
            modifier = Modifier.padding(spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = poll.question,
                    style = typography.label,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                when {
                    poll.closed -> ThreadBadge(text = "已结束", tone = ThreadBadgeTone.Neutral)
                    poll.voted -> ThreadBadge(text = "已投票", tone = ThreadBadgeTone.Ok)
                }
            }
            poll.options.forEach { option ->
                PollOptionRow(
                    option = option,
                    selected = option.id in selection,
                    multiSelect = poll.multiSelect,
                    resultsVisible = poll.resultsVisible,
                    enabled = interactive,
                    onToggle = { onToggle(option.id) },
                )
            }
            ThreadDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = buildString {
                        append("${poll.totalVotes} 票")
                        if (poll.multiSelect) append(" · 多选")
                    },
                    style = typography.meta,
                    color = colors.inkMuted,
                    modifier = Modifier.weight(1f),
                )
                when {
                    !canVote -> Text(
                        text = "当前来源不支持应用内投票",
                        style = typography.micro,
                        color = colors.inkMuted,
                    )

                    poll.closed -> Text(
                        text = "投票已结束",
                        style = typography.micro,
                        color = colors.inkMuted,
                    )

                    submitting -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        ThreadSpinner(size = 14.dp)
                        Text("提交中…", style = typography.micro, color = colors.inkMuted)
                    }

                    else -> ThreadButton(
                        onClick = onSubmit,
                        text = if (poll.voted) "更新投票" else "投票",
                        size = ThreadButtonSize.Compact,
                        enabled = selection.isNotEmpty() && changed,
                        modifier = Modifier.testTag("poll-submit"),
                    )
                }
            }
            if (!canVote && poll.voted) {
                Text(
                    text = "你已投的选项：${
                        poll.options.filter { it.id in poll.votedOptionIds }.joinToString("、") { it.label }
                    }",
                    style = typography.micro,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun PollOptionRow(
    option: ThreadPollOption,
    selected: Boolean,
    multiSelect: Boolean,
    resultsVisible: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val glyph = if (multiSelect) {
        if (selected) "☑" else "☐"
    } else {
        if (selected) "◉" else "○"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (enabled) {
                    Modifier
                        .clickable(role = Role.Checkbox, onClick = onToggle)
                        .semantics {
                            contentDescription = "${option.label}，${if (selected) "已选" else "未选"}"
                        }
                } else {
                    Modifier
                },
            )
            .testTag("poll-option-${option.id}"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = glyph,
                style = typography.uiBody,
                color = if (selected) colors.accent else colors.inkMuted,
            )
            Text(
                text = option.label,
                style = typography.uiBody,
                color = colors.ink,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (resultsVisible) {
                Text(
                    text = "${(option.percent * 100).toInt()}% · ${option.votes}",
                    style = typography.numeric,
                    color = colors.inkMuted,
                )
            }
        }
        if (resultsVisible) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(colors.hairline),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(option.percent.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(if (selected) colors.accent else colors.lineStrong),
                )
            }
        }
    }
}
