package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.theme.ThreadAccentV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadFontFamilyV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val SEGMENTED_MAX_WIDTH_DP = 360

/* ------------------------------------------------------------------------- */
/* Rows                                                                      */
/* ------------------------------------------------------------------------- */

@Composable
internal fun <T> SettingsChoiceRowV2(
    title: String,
    summary: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean,
    testTag: String,
) {
    SettingsControlShellV2(title = title, summary = summary) {
        ThreadSegmentedTabs(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            enabled = enabled,
            modifier = Modifier
                .widthIn(max = SEGMENTED_MAX_WIDTH_DP.dp)
                .fillMaxWidth()
                .testTag(testTag),
        )
    }
}

@Composable
internal fun SettingsControlShellV2(
    title: String,
    summary: String,
    content: @Composable () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabelV2(title = title, summary = summary)
        content()
    }
}

@Composable
internal fun SettingsStepperRowV2(
    title: String,
    summary: String,
    valueText: String,
    decreaseDescription: String,
    increaseDescription: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    enabled: Boolean,
    testTag: String,
) {
    val spacing = ThreadThemeV2.spacing
    val window = ThreadThemeV2.window
    val label: @Composable () -> Unit = {
        SettingsLabelV2(title = title, summary = summary)
    }
    val controls: @Composable () -> Unit = {
        SettingsStepperControlsV2(
            valueText = valueText,
            decreaseDescription = decreaseDescription,
            increaseDescription = increaseDescription,
            canDecrease = canDecrease,
            canIncrease = canIncrease,
            onDecrease = onDecrease,
            onIncrease = onIncrease,
            enabled = enabled,
        )
    }
    if (window.isPhone) {
        // Phone rows put the control under the two-line summary; keeping them
        // side by side squeezes the summary into the value/stepper.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s4)
                .testTag(testTag),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            label()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                controls()
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = spacing.s5, end = spacing.s3, top = spacing.s3, bottom = spacing.s3)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                label()
            }
            controls()
        }
    }
}

@Composable
private fun SettingsStepperControlsV2(
    valueText: String,
    decreaseDescription: String,
    increaseDescription: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    enabled: Boolean,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        Text(
            text = valueText,
            style = typography.numeric,
            color = if (enabled) colors.ink else colors.inkDisabled,
            maxLines = 1,
        )
        ThreadIconButton(
            contentDescription = decreaseDescription,
            onClick = onDecrease,
            enabled = enabled && canDecrease,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "−", style = typography.label, color = LocalContentColor.current)
        }
        ThreadIconButton(
            contentDescription = increaseDescription,
            onClick = onIncrease,
            enabled = enabled && canIncrease,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "+", style = typography.label, color = LocalContentColor.current)
        }
    }
}

@Composable
internal fun SettingsActionRowV2(
    title: String,
    summary: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabelV2(title = title, summary = summary, enabled = enabled)
        }
        action()
    }
}

@Composable
internal fun SettingsLabelV2(
    title: String,
    summary: String,
    enabled: Boolean = true,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
        Text(
            text = title,
            style = typography.uiBody,
            color = if (enabled) colors.ink else colors.inkDisabled,
            maxLines = 1,
        )
        Text(
            text = summary,
            style = typography.meta,
            color = if (enabled) colors.inkMuted else colors.inkDisabled,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SettingsFeedbackBannerV2(
    feedback: SettingsFeedbackV2,
    onDismiss: () -> Unit,
    /** 实验性：保存提示带修订号 — the confirmed revision appended to a success. */
    revision: Long? = null,
    modifier: Modifier = Modifier,
) {
    val base = when (feedback) {
        SettingsFeedbackV2.Saved -> "设置已保存"
        SettingsFeedbackV2.Reset -> "已恢复默认配置"
        is SettingsFeedbackV2.Failed -> feedback.message
    }
    val message = if (revision != null && !feedback.isError) "$base · r$revision" else base
    SettingsInlineBannerV2(
        message = message,
        isError = feedback.isError,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** One 44dp inline banner shared by the appearance and network sections. */
@Composable
internal fun SettingsInlineBannerV2(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (isError) colors.dangerSoft else colors.okSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = if (isError) colors.danger else colors.ok,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "×", style = typography.label, color = LocalContentColor.current)
        }
    }
}

@Composable
internal fun SettingsTypeScalePreviewV2(
    fontScale: Float,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    // The preview multiplies the real body token by the persisted scale, so the
    // sample and the rest of the UI change together instead of being an estimate.
    Text(
        text = "正文预览 · 界面文字随字号缩放 Aa 123",
        style = typography.uiBody.copy(fontSize = typography.uiBody.fontSize * fontScale),
        color = colors.inkSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s2)
            .testTag("settings-font-scale-preview"),
    )
}

internal fun themeLabel(theme: ThemeChoiceV2): String = when (theme) {
    ThemeChoiceV2.System -> "跟随系统"
    ThemeChoiceV2.Paper -> "Paper"
    ThemeChoiceV2.Graphite -> "Graphite"
    ThemeChoiceV2.Amoled -> "AMOLED"
}

internal fun themeSummary(theme: ThemeChoiceV2): String = when (theme) {
    ThemeChoiceV2.System -> "跟随操作系统的深色偏好；系统切换时实时换色"
    ThemeChoiceV2.Paper -> "暖纸浅色"
    ThemeChoiceV2.Graphite -> "深灰暗色"
    ThemeChoiceV2.Amoled ->
        "纯黑省电；重启后仍保持 AMOLED"
}

internal fun fontFamilyLabel(font: ThreadFontFamilyV2): String = when (font) {
    ThreadFontFamilyV2.System -> "系统"
    ThreadFontFamilyV2.Serif -> "衬线"
    ThreadFontFamilyV2.Mono -> "等宽"
}

internal fun accentLabel(accent: ThreadAccentV2): String = when (accent) {
    ThreadAccentV2.Default -> "Lacquer"
    ThreadAccentV2.Teal -> "青"
    ThreadAccentV2.Green -> "绿"
    ThreadAccentV2.Amber -> "琥珀"
    ThreadAccentV2.Rose -> "玫红"
    ThreadAccentV2.Violet -> "紫"
}

internal fun densityLabel(density: ThreadDensityV2): String = when (density) {
    ThreadDensityV2.Comfortable -> "舒适"
    ThreadDensityV2.Compact -> "紧凑"
    ThreadDensityV2.Spacious -> "宽松"
}

internal fun lineHeightLabel(percent: Int): String {
    val whole = percent / 100
    val fraction = (percent % 100).toString().padStart(2, '0')
    return "$whole.$fraction"
}