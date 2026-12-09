package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadKeycap
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadTheme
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
import androidx.compose.ui.unit.dp

/**
 * One displayed chord: the keys are separate keycaps, because `⌘ K` is two keys and a
 * single string would read as one.
 */
internal data class ShortcutChord(val keys: List<String>)

/** One implemented action. [scope] names where the chord applies, not a permission level. */
internal data class ShortcutRow(
    val action: String,
    val scope: String,
    val chords: List<ShortcutChord>,
)

private fun chord(vararg keys: String) = ShortcutChord(keys.toList())

private val modifierKey = "Ctrl/⌘"

/**
 * Only chords with a handler in the tree: the channel search box (`⌘K`), the reply dock
 * (`Ctrl+Enter`), the feed/list handlers (`J`/`K`, `Enter`, `O`), the page dismiss handler
 * (`Esc`) and the shortcut-reference chord (`?`). No row is included just because the
 * design board shows one.
 */
internal val implementedShortcutRows: List<ShortcutRow> = listOf(
    ShortcutRow("打开频道搜索", "频道", listOf(chord(modifierKey, "K"))),
    ShortcutRow("发送回复", "回复框", listOf(chord("Ctrl", "Enter"))),
    ShortcutRow("移动到下一条 / 上一条", "列表", listOf(chord("J"), chord("K"))),
    ShortcutRow("打开选中条目", "列表", listOf(chord("Enter"))),
    ShortcutRow("在阅读窗格中打开", "列表", listOf(chord("O"))),
    ShortcutRow("关闭浮层 / 返回", "页面", listOf(chord("Esc"))),
    ShortcutRow("打开快捷键参考", "帮助", listOf(chord("?"))),
)

/**
 * 快捷键：一张真实的键位表。
 *
 * There is no rebinding in the app, so there is no capture control; the search field only
 * filters this table and the footer states the limitation.
 */
@Composable
internal fun ShortcutPanel() {
    PanelTitle("快捷键设置", "当前版本已实现的固定键位")
    var query by remember { mutableStateOf("") }
    val rows = remember(query) { implementedShortcutRows.filter { it.matches(query) } }

    ThreadField(
        value = query,
        onValueChange = { query = it },
        type = ThreadFieldType.Search,
        placeholder = "搜索命令…",
        onClear = { query = "" },
        fieldContentDescription = "搜索快捷键",
    )

    SectionLabel("已实现 ${rows.size} 项")
    if (rows.isEmpty()) {
        EmptyHint("没有匹配的快捷键。")
    } else {
        ShortcutTable(rows)
    }
    BasicText(
        "键位由对应页面监听，仅在该界面生效；设置页不提供按键捕获或重绑定。",
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
    )
}

private fun ShortcutRow.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val needle = query.trim()
    return action.contains(needle, ignoreCase = true) ||
        scope.contains(needle, ignoreCase = true) ||
        chords.any { chord -> chord.keys.any { it.contains(needle, ignoreCase = true) } }
}

@Composable
private fun ShortcutTable(rows: List<ShortcutRow>) {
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
            ShortcutTableRow(row)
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
private fun ShortcutTableRow(row: ShortcutRow) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s16, vertical = spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(row.action, style = typography.body.copy(color = colors.ink))
            BasicText(row.scope, style = typography.meta.copy(color = colors.inkMuted))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s4)) {
            row.chords.forEachIndexed { index, chord ->
                if (index > 0) {
                    BasicText("或", style = typography.meta.copy(color = colors.inkMuted))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                    chord.keys.forEach { key -> ThreadKeycap(text = key) }
                }
            }
        }
    }
}
