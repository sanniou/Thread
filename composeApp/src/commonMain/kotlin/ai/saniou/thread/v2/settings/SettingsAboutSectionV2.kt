package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Settings -> 关于, plus the keyboard reference entry point.
 *
 * The shortcut sheet lives here because the shell has no `?` affordance: a row with a
 * real button is used instead of inventing a new global key binding. The sheet itself
 * renders `WorkbenchShortcutsV2.entries` (see [SettingsShortcutsSheetV2]).
 */
@Composable
internal fun SettingsAboutV2Content(
    about: SettingsAboutV2,
    onOpen: (String) -> Unit,
    onOpenShortcuts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsAboutRowV2(label = "版本", value = about.version)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsAboutRowV2(label = "构建", value = about.build)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = spacing.s5, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SettingsLabelV2(
                    title = "快捷键",
                    summary = "查看工作台真正注册的全局按键",
                )
            }
            ThreadButton(
                onClick = onOpenShortcuts,
                text = "查看",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                contentDescription = "查看快捷键",
                modifier = Modifier.testTag("settings-shortcuts-open"),
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadButton(
                onClick = { onOpen(about.sourceUrl) },
                text = "源代码",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onOpen(about.issuesUrl) },
                text = "问题反馈",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        Text(
            text = "第三方依赖的许可证随各自发布包提供；应用内暂未内置许可证清单。",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(
                start = spacing.s5,
                end = spacing.s5,
                bottom = spacing.s4,
            ),
        )
    }
}

@Composable
private fun SettingsAboutRowV2(label: String, value: String) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Text(
            text = label,
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = typography.numeric,
            color = colors.inkSecondary,
            maxLines = 1,
        )
    }
}
