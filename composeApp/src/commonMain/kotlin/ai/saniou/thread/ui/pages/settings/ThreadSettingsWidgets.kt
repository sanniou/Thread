package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadTabItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadTheme

/**
 * Shared row grammar for the settings panels.
 *
 * The deleted legacy sections used the components stack; these helpers express the
 * same intent with the design primitives the rest of the new settings page uses.
 * Keeping them in one file means every panel has identical padding, label spacing
 * and banner behaviour instead of five slightly different copies.
 */

@Composable
internal fun SettingsNote(
    text: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
) {
    BasicText(
        text = text,
        style = ThreadTheme.typography.meta.copy(
            color = if (error) ThreadTheme.colors.danger else ThreadTheme.colors.inkMuted,
        ),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(
            horizontal = ThreadTheme.spacing.s4,
            vertical = ThreadTheme.spacing.s8,
        ),
    )
}

@Composable
internal fun SettingsLabel(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
        BasicText(
            text = title,
            style = typography.bodyStrong.copy(
                color = if (enabled) colors.ink else colors.inkDisabled,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        summary?.let {
            BasicText(
                text = it,
                style = typography.meta.copy(
                    color = if (enabled) colors.inkMuted else colors.inkDisabled,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Two-line label + trailing action; the workhorse of the maintenance sections. */
@Composable
internal fun SettingsActionRow(
    title: String,
    summary: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(
                horizontal = ThreadTheme.spacing.s4,
                vertical = ThreadTheme.spacing.s8,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabel(title = title, summary = summary, enabled = enabled)
        }
        action()
    }
}

/** A labelled control block: label above, control below. */
@Composable
internal fun SettingsControlBlock(
    title: String,
    summary: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = ThreadTheme.spacing.s4,
                vertical = ThreadTheme.spacing.s8,
            ),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(title = title, summary = summary, enabled = enabled)
        content()
    }
}

/**
 * A small option group. Values are rendered as a [ThreadSegmented] when they fit the
 * primitive's five-item limit; longer catalogues use chips in the calling panel.
 */
@Composable
internal fun <T> SettingsOptionRow(
    title: String,
    summary: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean,
    testTag: String,
) {
    SettingsControlBlock(title = title, summary = summary, enabled = enabled) {
        ThreadSegmented(
            items = options.map { value -> ThreadTabItem(value.toString(), label(value)) },
            selectedId = selected.toString(),
            onSelect = { id ->
                options.firstOrNull { it.toString() == id }?.let(onSelect)
            },
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
internal fun SettingsInlineBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (isError) colors.dangerSoft else colors.successSoft)
            .padding(start = ThreadTheme.spacing.s12, end = ThreadTheme.spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        BasicText(
            text = message,
            style = typography.body.copy(
                color = if (isError) colors.danger else colors.success,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            text = "关闭",
            onClick = onDismiss,
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
    }
}

/** Feedback strings are model-level; each panel only maps its own success wording. */
internal fun feedbackMessage(
    feedback: ai.saniou.thread.feature.settings.SettingsFeedback,
    savedText: String,
    resetText: String = savedText,
): String = when (feedback) {
    ai.saniou.thread.feature.settings.SettingsFeedback.Saved -> savedText
    ai.saniou.thread.feature.settings.SettingsFeedback.Reset -> resetText
    is ai.saniou.thread.feature.settings.SettingsFeedback.Failed -> feedback.message
}
