package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag

/**
 * First structural problem of the builder, or null when 发布 may send it.
 *
 * The page only offers 2..N options and no duration/selection-range inputs, so validation is
 * exactly what the user can still get wrong: a blank question, blank rows, duplicates and the
 * two hard bounds. A blank poll is invalid on purpose — activating 添加投票 is a promise to
 * fill it, and 发布 stays disabled with the reason visible instead of dropping the poll.
 */
internal fun composePollIssue(poll: PostPollDraft?): String? {
    if (poll == null) return null
    val options = poll.options.map(String::trim)
    return when {
        poll.question.isBlank() -> "请输入投票问题"
        poll.options.size < PostPollDraft.MIN_OPTIONS ->
            "至少需要 ${PostPollDraft.MIN_OPTIONS} 个选项"
        poll.options.size > PostPollDraft.MAX_OPTIONS ->
            "最多 ${PostPollDraft.MAX_OPTIONS} 个选项"
        options.any(String::isBlank) -> "选项不能为空"
        options.distinct().size != options.size -> "选项不能重复"
        !poll.isValid -> "投票内容不完整"
        else -> null
    }
}

/** The wire payload: trimmed question and options, blanks already rejected by validation. */
internal fun PostPollDraft.normalizedPoll(): PostPollDraft = copy(
    question = question.trim(),
    options = options.map(String::trim),
)

/**
 * Capability-gated poll section of the page.
 *
 * A source without poll creation gets nothing at all; an active poll gets the one builder
 * below. Every edit is reported as a whole [PostPollDraft] (or null when removed), so the
 * page keeps a single state slot and one place to mark the draft dirty.
 */
@Composable
internal fun ThreadComposePollSection(
    poll: PostPollDraft?,
    supportsPoll: Boolean,
    enabled: Boolean,
    onChange: (PostPollDraft?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!supportsPoll) return
    if (poll == null) {
        ThreadButton(
            text = "添加投票",
            onClick = {
                onChange(PostPollDraft(question = "", options = listOf("", ""), multiple = false))
            },
            modifier = modifier,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = enabled,
        )
        return
    }
    ThreadComposePollEditor(
        poll = poll,
        enabled = enabled,
        onQuestionChange = { question -> onChange(poll.copy(question = question)) },
        onOptionChange = { index, text ->
            if (index in poll.options.indices) {
                onChange(
                    poll.copy(
                        options = poll.options.toMutableList().apply { set(index, text) },
                    ),
                )
            }
        },
        onOptionAdd = {
            if (poll.options.size < PostPollDraft.MAX_OPTIONS) {
                onChange(poll.copy(options = poll.options + ""))
            }
        },
        onOptionRemove = { index ->
            if (poll.options.size > PostPollDraft.MIN_OPTIONS) {
                onChange(
                    poll.copy(
                        options = poll.options.filterIndexed { i, _ -> i != index },
                    ),
                )
            }
        },
        onMultipleChange = { multiple -> onChange(poll.copy(multiple = multiple)) },
        onRemove = { onChange(null) },
        modifier = modifier,
    )
}

/**
 * The 投票 builder of the composer.
 *
 * Gated by the host: the page never calls this when the source does not advertise poll
 * creation. Rows are edited in place and can be blank mid-typing; [composePollIssue] is the
 * single gate for 发布. `minSelections`/`maxSelections` are deliberately absent — this page
 * offers single/multi choice only, so the server default applies.
 */
@Composable
internal fun ThreadComposePollEditor(
    poll: PostPollDraft,
    enabled: Boolean,
    onQuestionChange: (String) -> Unit,
    onOptionChange: (Int, String) -> Unit,
    onOptionAdd: () -> Unit,
    onOptionRemove: (Int) -> Unit,
    onMultipleChange: (Boolean) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val issue = composePollIssue(poll)
    val untouched = poll.question.isBlank() && poll.options.all(String::isBlank)
    val hint = when {
        issue == null -> "投票会随主题一起发布"
        untouched -> "填写问题和至少 2 个不重复的选项后才能发布"
        else -> issue
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radii.panel))
            .background(colors.accentSoft)
            .padding(spacing.s16)
            .testTag(ThreadComposeTestTags.Poll),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "投票",
                style = typography.heading.copy(color = colors.ink),
            )
            Spacer(Modifier.weight(1f))
            ThreadButton(
                text = "移除投票",
                onClick = onRemove,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = enabled,
            )
        }
        ThreadField(
            value = poll.question,
            onValueChange = onQuestionChange,
            modifier = Modifier.testTag(ThreadComposeTestTags.PollQuestion),
            type = ThreadFieldType.SingleLine,
            label = "投票问题",
            placeholder = "想问大家什么？",
            enabled = enabled,
            fieldContentDescription = "投票问题",
        )
        poll.options.forEachIndexed { index, option ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                BasicText(
                    text = "${index + 1}.",
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                )
                ThreadField(
                    value = option,
                    onValueChange = { onOptionChange(index, it) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ThreadComposeTestTags.pollOption(index)),
                    type = ThreadFieldType.SingleLine,
                    placeholder = "选项 ${index + 1}",
                    enabled = enabled,
                    fieldContentDescription = "投票选项 ${index + 1}",
                )
                if (poll.options.size > PostPollDraft.MIN_OPTIONS) {
                    ThreadIconButton(
                        contentDescription = "删除选项 ${index + 1}",
                        onClick = { onOptionRemove(index) },
                        variant = ThreadIconButtonVariant.Plain,
                        size = ThreadIconButtonSize.Small,
                        enabled = enabled,
                    ) {
                        ThreadIcon(
                            name = ThreadIconName.Close,
                            tint = if (enabled) colors.inkMuted else colors.inkDisabled,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            ThreadButton(
                text = "添加选项",
                onClick = onOptionAdd,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = enabled && poll.options.size < PostPollDraft.MAX_OPTIONS,
            )
            BasicText(
                text = "${poll.options.size}/${PostPollDraft.MAX_OPTIONS}",
                style = typography.meta.copy(
                    color = colors.inkMuted,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
        ThreadTabs(
            items = listOf(
                ThreadTabItem(id = "single", label = "单选"),
                ThreadTabItem(id = "multi", label = "多选"),
            ),
            selectedId = if (poll.multiple) "multi" else "single",
            onSelect = { id -> onMultipleChange(id == "multi") },
            modifier = Modifier.fillMaxWidth(),
        )
        BasicText(
            text = hint,
            style = typography.meta.copy(
                color = if (issue != null && !untouched) colors.danger else colors.inkMuted,
            ),
        )
    }
}
