package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadKeycap
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.SettingsShortcutCaptureSheet
import ai.saniou.thread.feature.settings.ShortcutCaptureTarget
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * The commands this product tree really dispatches, with the wording of the board's panel.
 *
 * The list is [threadWorkspaceShortcutIds]-shaped: every row here has a branch in the one
 * workspace key handler, so the panel cannot advertise a chord the app ignores. Page-scoped
 * keys (reply `⌘Enter`, list `J`/`K`) stay out — they only work while that page has focus.
 */
internal data class ShortcutRow(
    val id: WorkbenchShortcutId,
    val action: String,
    val scope: String,
    val group: ShortcutGroup = ShortcutGroup.Global,
)

/**
 * The groups the table prints. They follow the board's own split (通用 / 阅读 / 窗口) rather
 * than the help sheet's, because this table is where a reader rebinds a chord and the first
 * question is "what does it act on".
 */
internal enum class ShortcutGroup(val label: String) {
    Global("通用"),
    Reading("阅读与导航"),
    Window("窗口与外观"),
}

/**
 * Every action the workspace really dispatches, one row each — the whole
 * [ai.saniou.thread.feature.shell.WorkbenchShortcuts.entries] table, not a hand-picked
 * subset.
 *
 * The previous list stopped at seven rows and silently hid the pane, rail and help chords,
 * so a reader could not see (let alone rebind) eight bindings that were live. The list is
 * now total by construction: `implementedShortcutRows` is asserted against the registry in
 * `SettingsShortcutPanelCoverageTest`, so a chord added to the registry without a row fails
 * the build instead of disappearing from Settings.
 *
 * [ShortcutRow.scope] keeps the board's wording: 全局 for workspace-level chords, 频道 for
 * the ones that need the Channels destination, 阅读 for the reader panes.
 */
internal val implementedShortcutRows: List<ShortcutRow> = listOf(
    // ⌘K is the board's 打开搜索. The product tree has no command palette, so the handler
    // dispatches this row's chord straight to the one search surface that exists.
    ShortcutRow(WorkbenchShortcutId.Palette, "打开搜索", "全局", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.Search, "快速搜索", "全局", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.Help, "快捷键参考", "全局", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.Settings, "打开设置", "全局", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.Back, "关闭浮层 / 返回", "全局", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.Refresh, "刷新当前页", "全局", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.NewTopic, "新建帖子", "频道", ShortcutGroup.Global),
    ShortcutRow(WorkbenchShortcutId.QuickPanel, "通知快捷面板", "全局", ShortcutGroup.Global),
    ShortcutRow(
        WorkbenchShortcutId.Destination,
        "切换目的地（⌘1–⌘5）",
        "全局",
        ShortcutGroup.Reading,
    ),
    ShortcutRow(WorkbenchShortcutId.ListOnly, "仅显示列表", "阅读", ShortcutGroup.Reading),
    ShortcutRow(WorkbenchShortcutId.ReadingPane, "显示阅读窗格", "阅读", ShortcutGroup.Reading),
    ShortcutRow(WorkbenchShortcutId.PaneFocus, "切换窗格焦点", "阅读", ShortcutGroup.Reading),
    ShortcutRow(WorkbenchShortcutId.ToggleRail, "展开 / 收起导航栏", "全局", ShortcutGroup.Window),
    ShortcutRow(
        WorkbenchShortcutId.ToggleSourceColumn,
        "显示 / 隐藏来源栏",
        "全局",
        ShortcutGroup.Window,
    ),
    ShortcutRow(WorkbenchShortcutId.ThemeCycle, "切换主题", "全局", ShortcutGroup.Window),
    ShortcutRow(WorkbenchShortcutId.NewWindow, "新建窗口", "全局", ShortcutGroup.Window),
)

/** Chords printed beside one action before the rest collapse into a `+N` count. */
private const val MAX_INLINE_CHORDS = 2

/**
 * 快捷键设置: a real rebindable table.
 *
 * Every row shows its *effective* chord (defaults with the persisted overrides applied) and
 * captures a new one through [SettingsShortcutCaptureSheet]. A captured chord that another
 * action already holds is refused with that action's name — never saved twice — and 重置
 * restores the default by dropping the override. The footer states the two honest limits:
 * page-scoped keys are not rebindable here, and an unsupported key cannot be stored.
 */
@Composable
internal fun ShortcutPanel(
    overrides: Map<String, String> = emptyMap(),
    onOverridesChange: (Map<String, String>) -> Unit = {},
) {
    PanelTitle("快捷键设置", "自定义快捷键，提升操作效率")
    var query by remember { mutableStateOf("") }
    var capture by remember { mutableStateOf<ShortcutRow?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val rows = remember(query) {
        implementedShortcutRows.filter { row -> row.matches(query) || effectiveChords(overrides, row.id)
            .any { chord -> chord.label.contains(query.trim(), ignoreCase = true) } }
    }

    ThreadField(
        value = query,
        onValueChange = { query = it },
        type = ThreadFieldType.Search,
        placeholder = "搜索命令…",
        onClear = { query = "" },
        fieldContentDescription = "搜索快捷键",
    )

    SectionLabel("可重绑定 ${rows.size} 项")
    if (rows.isEmpty()) {
        EmptyHint("没有匹配的快捷键。")
    } else {
        // Grouped, in [ShortcutGroup] order: a flat sixteen-row list made a reader scan the
        // whole table to find the pane chords. A group with no surviving row prints nothing.
        ShortcutGroup.entries.forEach { group ->
            val groupRows = rows.filter { it.group == group }
            if (groupRows.isNotEmpty()) {
                SectionLabel(group.label)
                ShortcutTable(
                    rows = groupRows,
                    overrides = overrides,
                    onCapture = { capture = it },
                    onReset = { row ->
                        onOverridesChange(clearShortcutOverride(overrides, row.id))
                        notice = "已恢复默认键位：${row.action}" to false
                    },
                )
            }
        }
    }
    notice?.let { (text, failed) ->
        BasicText(
            text,
            style = ThreadTheme.typography.meta.copy(
                color = if (failed) ThreadTheme.colors.danger else ThreadTheme.colors.inkMuted,
            ),
            modifier = Modifier.testTag("settings-shortcut-notice"),
        )
    }
    // No chord is spelled out here: the table above is the only place a key is printed, so
    // this note cannot disagree with the binding that really fires (and stays correct on a
    // platform whose primary modifier is Ctrl rather than ⌘).
    BasicText(
        "上表的键位由工作区统一监听，输入框获得焦点时只保留组合键。" +
            "回复框与列表的按键随焦点生效，不在此处重绑定。",
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
    )

    capture?.let { row ->
        SettingsShortcutCaptureSheet(
            target = ShortcutCaptureTarget(
                actionId = row.id.stableId,
                slot = null,
                title = row.action,
            ),
            onDismiss = { capture = null },
            onCaptured = { spec ->
                capture = null
                when (val result = applyShortcutRebind(overrides, row.id, null, spec)) {
                    is ShortcutRebind.Accepted -> {
                        onOverridesChange(result.overrides)
                        notice = "已保存：${row.action}" to false
                    }

                    is ShortcutRebind.Conflict -> {
                        notice = "「${rowLabel(result.owner.id)}」已使用这个组合键，未保存" to true
                    }

                    ShortcutRebind.Unsupported -> {
                        notice = "这个组合键无法保存，请换一个" to true
                    }
                }
            },
        )
    }
}

/**
 * The name of the action that already owns a chord.
 *
 * A row this panel renders keeps its own wording (⌘K is 打开搜索 here, 命令面板 in the
 * preview registry), so the conflict names the action the reader can actually see.
 */
private fun rowLabel(id: WorkbenchShortcutId): String =
    implementedShortcutRows.firstOrNull { it.id == id }?.action
        ?: ai.saniou.thread.feature.shell.WorkbenchShortcuts.entries
            .firstOrNull { it.id == id }?.action
        ?: id.stableId

private fun ShortcutRow.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val needle = query.trim()
    return action.contains(needle, ignoreCase = true) || scope.contains(needle, ignoreCase = true)
}

@Composable
private fun ShortcutTable(
    rows: List<ShortcutRow>,
    overrides: Map<String, String>,
    onCapture: (ShortcutRow) -> Unit,
    onReset: (ShortcutRow) -> Unit,
) {
    ThreadSurface(contentPadding = 0.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(
                horizontal = ThreadTheme.spacing.s16,
                vertical = ThreadTheme.spacing.s8,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TableHeading("操作", Modifier.weight(1f))
            TableHeading("键位", Modifier)
        }
        rows.forEach { row ->
            ThreadHairline()
            ShortcutTableRow(
                row = row,
                chords = effectiveChords(overrides, row.id),
                rebound = isRebound(overrides, row.id),
                onCapture = { onCapture(row) },
                onReset = { onReset(row) },
            )
        }
    }
}

@Composable
private fun TableHeading(text: String, modifier: Modifier) {
    BasicText(
        text,
        style = ThreadTheme.typography.label.copy(color = ThreadTheme.colors.inkMuted),
        modifier = modifier.padding(vertical = ThreadTheme.spacing.s2),
    )
}

@Composable
private fun ShortcutTableRow(
    row: ShortcutRow,
    chords: List<ai.saniou.thread.feature.shell.WorkbenchShortcutChord>,
    rebound: Boolean,
    onCapture: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s16, vertical = spacing.s6)
            .testTag("settings-shortcut-row-${row.id.stableId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(row.action, style = typography.body.copy(color = colors.ink))
            BasicText(
                if (rebound) "${row.scope} · 已自定义" else row.scope,
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s4)) {
            // Two chords fit beside the action; 切换目的地 holds five (⌘1–⌘5) and printing
            // them all pushed the 更改 button out of the row. The remainder is stated as a
            // count instead of being dropped silently.
            chords.take(MAX_INLINE_CHORDS).forEach { chord ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                    // One cap per key: the board draws ⌘ and K separately, and a joined
                    // label would read as a single key.
                    chordKeycaps(chord).forEach { key -> ThreadKeycap(text = key) }
                }
            }
            if (chords.size > MAX_INLINE_CHORDS) {
                BasicText(
                    "+${chords.size - MAX_INLINE_CHORDS}",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
        }
        ThreadButton(
            text = "更改",
            onClick = onCapture,
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
            modifier = Modifier.testTag("settings-shortcut-change-${row.id.stableId}"),
        )
        if (rebound) {
            ThreadButton(
                text = "重置",
                onClick = onReset,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                modifier = Modifier.testTag("settings-shortcut-reset-${row.id.stableId}"),
            )
        }
    }
}
