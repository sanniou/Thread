package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.shell.WorkbenchShortcutCategory
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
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
import androidx.compose.ui.text.style.TextOverflow

private const val SHORTCUT_SHEET_TAG = "settings-shortcuts-sheet"

/**
 * The keyboard reference sheet (spec §4.6), rendered from the shell's own table and
 * grouped by [WorkbenchShortcutCategory].
 *
 * [WorkbenchShortcuts.entries] is the single source of truth: `WorkbenchShell`
 * resolves key events through the same object, so this sheet cannot list a binding
 * the shell does not implement. It opens from `?` anywhere ([WorkbenchShell]) and from
 * Settings -> 关于, both of which dispatch the same `OpenShortcutHelp` action.
 *
 * Page-scoped keys (feed multi-select, composer `⌘/Ctrl+Enter`, Esc inside sheets) are
 * deliberately absent: they only work while that page owns focus, and the footnote
 * says so instead of implying they are global.
 */
@Composable
internal fun SettingsShortcutsSheet(
    onDismiss: () -> Unit,
    /** Persisted rebinds; the sheet renders the same effective table the shell matches. */
    overrides: Map<String, String> = emptyMap(),
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val entries = WorkbenchShortcuts.effectiveEntries(overrides)
    ThreadSheetScaffold(
        title = "快捷键",
        subtitle = "由 WorkbenchShell 注册的全局按键；按 ? 可随时打开",
        onDismiss = onDismiss,
        dismissContentDescription = "关闭快捷键",
        modifier = Modifier.testTag(SHORTCUT_SHEET_TAG),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            WorkbenchShortcutCategory.entries.forEach { category ->
                val categoryEntries = entries.filter { it.category == category }
                if (categoryEntries.isEmpty()) return@forEach
                ThreadSectionHeader(title = category.label)
                categoryEntries.forEachIndexed { index, entry ->
                    if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = ThreadTheme.spacing.s6,
                                vertical = ThreadTheme.spacing.s4,
                            )
                            .testTag("settings-shortcut-${entry.id.stableId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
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
            }
            Text(
                text = "列表多选、编辑器发送和浮层关闭属于各自页面的按键，不在此表中。",
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(
                    start = ThreadTheme.spacing.s6,
                    end = ThreadTheme.spacing.s6,
                    top = ThreadTheme.spacing.s3,
                    bottom = ThreadTheme.spacing.s4,
                ),
            )
        }
    }
}
