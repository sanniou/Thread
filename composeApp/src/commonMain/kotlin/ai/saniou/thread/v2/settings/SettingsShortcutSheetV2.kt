package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

private const val SHORTCUT_SHEET_TAG = "settings-shortcuts-sheet"

/**
 * The keyboard reference sheet (spec §4.6), rendered from the shell's own table.
 *
 * [WorkbenchShortcutsV2.entries] is the single source of truth: `WorkbenchShell`
 * resolves key events through the same object, so this sheet cannot list a binding
 * the shell does not implement. It is opened from Settings -> 关于 because the shell
 * has no `?` affordance yet; no new global key binding was invented for it.
 *
 * Page-scoped keys (feed multi-select, composer `⌘/Ctrl+Enter`, Esc inside sheets) are
 * deliberately absent: they only work while that page owns focus, and the footnote
 * says so instead of implying they are global.
 */
@Composable
internal fun SettingsShortcutsSheetV2(onDismiss: () -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = "快捷键",
        subtitle = "由 WorkbenchShell 注册的全局按键",
        onDismiss = onDismiss,
        dismissContentDescription = "关闭快捷键",
        modifier = Modifier.testTag(SHORTCUT_SHEET_TAG),
    ) {
        WorkbenchShortcutsV2.entries.forEachIndexed { index, entry ->
            if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = ThreadThemeV2.spacing.s6,
                        vertical = ThreadThemeV2.spacing.s4,
                    )
                    .testTag("settings-shortcut-${entry.id.stableId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s4),
            ) {
                Text(
                    text = entry.action,
                    style = typography.uiBody,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = entry.keysLabel,
                    style = typography.numeric,
                    color = colors.inkSecondary,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = "列表多选、编辑器发送和浮层关闭属于各自页面的按键，不在此表中。",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(
                start = ThreadThemeV2.spacing.s6,
                end = ThreadThemeV2.spacing.s6,
                top = ThreadThemeV2.spacing.s3,
                bottom = ThreadThemeV2.spacing.s4,
            ),
        )
    }
}
