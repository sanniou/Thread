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
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.feature.settings.SettingsShortcutCaptureSheet
import ai.saniou.thread.feature.settings.ShortcutCaptureTarget
import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.ui.shell.ThreadDestination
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * One row of the 快捷键 table.
 *
 * [wired] is the honesty flag: a row is either dispatched by the workspace key handler or
 * marked 未接入 and kept out of the rebindable table. [slot] is the destination index for
 * ⌘1–⌘5, so each destination has its own binding and its own conflict report.
 */
internal data class ShortcutRow(
    val id: WorkbenchShortcutId,
    val action: String,
    val scope: String,
    val group: ShortcutGroup = ShortcutGroup.Global,
    val wired: Boolean = true,
    val slot: Int? = null,
) {
    /** Stable test/aggregate key: destination rows share [id], so the slot disambiguates. */
    val key: String get() = if (slot == null) id.stableId else "${id.stableId}#$slot"
}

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
 * Every action the shell registry holds, one row each — with the seven chords the product
 * does not dispatch marked [ShortcutRow.wired] = false instead of being printed as live.
 *
 * Destination is five rows because ⌘1–⌘5 are five independent bindings: a single row that
 * printed `⌘1 ⌘2 +3` had no way to rebind ⌘3–⌘5 and rebinding it replaced all five.
 *
 * `SettingsShortcutPanelCoverageTest` asserts that this list covers the registry and that
 * every wired row's default chord resolves back to that row. The unwired rows are printed in
 * a separate 未接入 block, never under 可重绑定.
 */
internal val shortcutRows: List<ShortcutRow> = buildList {
    add(ShortcutRow(WorkbenchShortcutId.Palette, "打开搜索", "全局", ShortcutGroup.Global))
    add(ShortcutRow(WorkbenchShortcutId.Search, "快速搜索", "全局", ShortcutGroup.Global))
    add(ShortcutRow(WorkbenchShortcutId.Settings, "打开设置", "全局", ShortcutGroup.Global))
    add(ShortcutRow(WorkbenchShortcutId.Back, "关闭浮层 / 返回", "全局", ShortcutGroup.Global))
    add(ShortcutRow(WorkbenchShortcutId.Refresh, "刷新当前页", "全局", ShortcutGroup.Global))
    add(ShortcutRow(WorkbenchShortcutId.NewTopic, "新建帖子", "频道", ShortcutGroup.Global))
    ThreadDestination.primaryShortcutDestinations.forEachIndexed { slot, destination ->
        add(
            ShortcutRow(
                id = WorkbenchShortcutId.Destination,
                action = "切换到${destination.label}",
                scope = "全局",
                group = ShortcutGroup.Reading,
                slot = slot,
            ),
        )
    }
    add(ShortcutRow(WorkbenchShortcutId.ThemeCycle, "切换主题", "全局", ShortcutGroup.Window))
    add(ShortcutRow(WorkbenchShortcutId.NewWindow, "新建窗口", "全局", ShortcutGroup.Window))
    // Registered in the shell preview tree, but this product has no pane, rail, quick-panel
    // or help surface to act on. They are listed as 未接入, not advertised as working.
    add(ShortcutRow(WorkbenchShortcutId.Help, "快捷键参考", "全局", wired = false))
    add(ShortcutRow(WorkbenchShortcutId.QuickPanel, "通知快捷面板", "全局", wired = false))
    add(ShortcutRow(WorkbenchShortcutId.ListOnly, "仅显示列表", "阅读", wired = false))
    add(ShortcutRow(WorkbenchShortcutId.ReadingPane, "显示阅读窗格", "阅读", wired = false))
    add(ShortcutRow(WorkbenchShortcutId.PaneFocus, "切换窗格焦点", "阅读", wired = false))
    add(ShortcutRow(WorkbenchShortcutId.ToggleRail, "展开 / 收起导航栏", "全局", wired = false))
    add(
        ShortcutRow(
            WorkbenchShortcutId.ToggleSourceColumn,
            "显示 / 隐藏来源栏",
            "全局",
            wired = false,
        ),
    )
}

/** Rows the table offers for rebinding — never a chord the handler ignores. */
internal val rebindableShortcutRows: List<ShortcutRow> = shortcutRows.filter { it.wired }

/**
 * 快捷键设置: a real rebindable table plus an explicit 未接入 list.
 *
 * Every wired row shows its *effective* chord (defaults with the persisted overrides
 * applied) and captures a new one through [SettingsShortcutCaptureSheet]. A captured chord
 * that another row already holds is refused with that row's name — never saved twice — and
 * 重置 restores the default by dropping the override.
 */
@Composable
internal fun ShortcutPanel(
    overrides: Map<String, String> = emptyMap(),
    notice: Pair<String, Boolean>? = null,
    onRebind: (ShortcutRow, String) -> Unit = { _, _ -> },
    onReset: (ShortcutRow) -> Unit = {},
) {
    PanelTitle("快捷键设置", "自定义快捷键，提升操作效率")
    var query by remember { mutableStateOf("") }
    var capture by remember { mutableStateOf<ShortcutRow?>(null) }
    val wiredRows = remember(query, overrides) {
        rebindableShortcutRows.filter { row -> row.matches(query, overrides) }
    }
    val unwiredRows = remember(query) {
        shortcutRows.filter { row -> !row.wired && row.matches(query, emptyMap()) }
    }

    ThreadField(
        value = query,
        onValueChange = { query = it },
        type = ThreadFieldType.Search,
        placeholder = "搜索命令…",
        onClear = { query = "" },
        fieldContentDescription = "搜索快捷键",
    )

    SectionLabel("可重绑定 ${wiredRows.size} 项")
    if (wiredRows.isEmpty() && unwiredRows.isEmpty()) {
        EmptyHint("没有匹配的快捷键。")
    } else {
        // Grouped, in [ShortcutGroup] order: a flat list made a reader scan the whole table
        // to find the pane chords. A group with no surviving row prints nothing.
        ShortcutGroup.entries.forEach { group ->
            val groupRows = wiredRows.filter { it.group == group }
            if (groupRows.isNotEmpty()) {
                SectionLabel(group.label)
                ShortcutTable(
                    rows = groupRows,
                    overrides = overrides,
                    onCapture = { capture = it },
                    onReset = onReset,
                )
            }
        }
        if (unwiredRows.isNotEmpty()) {
            SectionLabel("未接入（当前版本不响应这些按键）")
            BasicText(
                "下列按键已在注册表里保留，但产品还没有对应界面；它们不能在此重绑定，" +
                    "按下也不会触发操作。",
                style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
            )
            UnwiredShortcutTable(rows = unwiredRows, overrides = overrides)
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
                slot = row.slot,
                title = row.action,
            ),
            onDismiss = { capture = null },
            onCaptured = { spec ->
                capture = null
                onRebind(row, spec)
            },
        )
    }
}

/**
 * Wires the panel to the repository, re-reading it for every write.
 *
 * The Settings page renders a `collectAsState` snapshot. Two captures completed before the
 * next recomposition would otherwise both build on the same old map and the second save
 * would drop the first. [rebindShortcutAndSave] reads the latest document, which makes both
 * writes cumulative; the notice still belongs to the row the reader pressed.
 */
@Composable
internal fun ShortcutSettingsSection(
    overrides: Map<String, String>,
    repository: AppearanceRepository,
) {
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    ShortcutPanel(
        overrides = overrides,
        notice = notice,
        onRebind = { row, spec ->
            scope.launch {
                when (val result = rebindShortcutAndSave(repository, row.id, row.slot, spec)) {
                    is ShortcutRebind.Accepted -> notice = "已保存：${row.action}" to false
                    is ShortcutRebind.Conflict -> {
                        val owner = shortcutRowLabel(result.owner.id, result.ownerSlot)
                        notice = "「$owner」已使用这个组合键，未保存" to true
                    }

                    ShortcutRebind.Unsupported -> notice = "这个组合键无法保存，请换一个" to true
                }
            }
        },
        onReset = { row ->
            scope.launch {
                resetShortcutAndSave(repository, row.id, row.slot)
                notice = "已恢复默认键位：${row.action}" to false
            }
        },
    )
}

/**
 * The name of the row that already owns a chord.
 *
 * A destination conflict names the occupied slot; every other action has one row. A row
 * this panel renders keeps its own wording (⌘K is 打开搜索 here, 命令面板 in the registry).
 */
internal fun shortcutRowLabel(id: WorkbenchShortcutId, slot: Int?): String =
    shortcutRows.firstOrNull { it.id == id && (slot == null || it.slot == slot) }?.action
        ?: ai.saniou.thread.feature.shell.WorkbenchShortcuts.entries
            .firstOrNull { it.id == id }?.action
        ?: id.stableId

private fun ShortcutRow.matches(
    query: String,
    overrides: Map<String, String>,
): Boolean {
    if (query.isBlank()) return true
    val needle = query.trim()
    return action.contains(needle, ignoreCase = true) ||
        scope.contains(needle, ignoreCase = true) ||
        effectiveChords(overrides, id, slot).any {
            it.label.contains(needle, ignoreCase = true)
        }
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
                chords = effectiveChords(overrides, row.id, row.slot),
                rebound = isRebound(overrides, row.id, row.slot),
                onCapture = { onCapture(row) },
                onReset = { onReset(row) },
            )
        }
    }
}

/** The 未接入 rows: action, honest status and the registered chord, with no controls. */
@Composable
private fun UnwiredShortcutTable(
    rows: List<ShortcutRow>,
    overrides: Map<String, String>,
) {
    ThreadSurface(contentPadding = 0.dp) {
        rows.forEachIndexed { index, row ->
            if (index > 0) ThreadHairline()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .padding(horizontal = ThreadTheme.spacing.s16, vertical = ThreadTheme.spacing.s6)
                    .testTag("settings-shortcut-unwired-${row.key}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s12),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        row.action,
                        style = ThreadTheme.typography.body.copy(
                            color = ThreadTheme.colors.inkMuted,
                        ),
                    )
                    BasicText(
                        "未接入",
                        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                    )
                }
                ShortcutKeycaps(effectiveChords(overrides, row.id, row.slot))
            }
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
    chords: List<WorkbenchShortcutChord>,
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
            .testTag("settings-shortcut-row-${row.key}"),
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
        ShortcutKeycaps(chords)
        ThreadButton(
            text = "更改",
            onClick = onCapture,
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
            modifier = Modifier.testTag("settings-shortcut-change-${row.key}"),
        )
        if (rebound) {
            ThreadButton(
                text = "重置",
                onClick = onReset,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                modifier = Modifier.testTag("settings-shortcut-reset-${row.key}"),
            )
        }
    }
}

/**
 * The chords printed beside one action.
 *
 * Destination rows carry exactly one chord after the five-row split, so the old `+N`
 * truncation is gone: every printed cap belongs to the row beside it.
 */
@Composable
private fun ShortcutKeycaps(chords: List<WorkbenchShortcutChord>) {
    val spacing = ThreadTheme.spacing
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s4)) {
        chords.forEach { chord ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                // One cap per key: the board draws ⌘ and K separately, and a joined
                // label would read as a single key.
                chordKeycaps(chord).forEach { key -> ThreadKeycap(text = key) }
            }
        }
    }
}
