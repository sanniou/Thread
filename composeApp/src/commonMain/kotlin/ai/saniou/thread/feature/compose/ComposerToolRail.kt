package ai.saniou.thread.feature.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme

internal const val COMPOSER_TOOLS_TAG = "thread-composer-tools"
internal const val COMPOSER_QUICK_PANEL_TAG = "thread-composer-quick-panel"
internal const val COMPOSER_SUGGESTIONS_TAG = "thread-composer-suggestions"
internal const val COMPOSER_EDIT_SHEET_TAG = "thread-composer-edit-sheet"
internal const val COMPOSER_CARET_PAD_TAG = "thread-composer-caret-pad"

/**
 * The composer tool rail: the buttons that stay one click away.
 *
 * It shows only tools the source can honour ([availability] is capability-derived). The
 * remaining tools live behind 更多, and `⌘` opens the searchable quick panel — the same tool
 * list, filtered by keyword, so the rail can stay short without hiding a capability.
 */
@Composable
fun ComposerToolRail(
    availability: ComposerToolAvailability,
    onTool: (ComposerTool) -> Unit,
    modifier: Modifier = Modifier,
    /** Bumped by the surface's Ctrl/⌘+Shift+P handler; opens the searchable palette. */
    quickPanelNonce: Int = 0,
    /** True while the inline emoji strip is open; the button then reads 收起表情. */
    emojiOpen: Boolean = false,
    /**
     * 撤销/重做/剪切/复制/粘贴 + 光标方向键盘, on their own row under the tools.
     *
     * Null (previews, tests that only exercise the tool list) hides the whole row instead of
     * rendering disabled placeholders. The dock and the full compose page both pass the
     * controls built over their own `ComposerTextState`.
     */
    editControls: ComposerEditControls? = null,
    trailing: @Composable () -> Unit = {},
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    var gridOpen by remember { mutableStateOf(false) }
    var quickOpen by remember { mutableStateOf(false) }
    var editOpen by remember { mutableStateOf(false) }
    LaunchedEffect(quickPanelNonce) {
        if (quickPanelNonce > 0) quickOpen = true
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag(COMPOSER_TOOLS_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        visibleRailTools(availability).forEach { tool ->
            ComposerToolButton(
                tool = tool,
                selected = tool == ComposerTool.Emoji && emojiOpen,
                onClick = { onTool(tool) },
            )
        }
        ThreadIconButton(
            contentDescription = "更多工具",
            onClick = { gridOpen = true },
            size = ThreadIconButtonSize.Compact,
        ) { Text("⋯", style = typography.sectionTitle, color = colors.inkMuted) }
        ThreadIconButton(
            contentDescription = "工具面板",
            onClick = { quickOpen = true },
            size = ThreadIconButtonSize.Compact,
        ) { Text("⌘", style = typography.label, color = colors.inkMuted) }
        if (editControls != null) {
            // 撤销/重做 stay one click away (they are the two the reader reaches for while
            // typing); the rest of the 内容操作 group is the reference's single menu button,
            // which is why adding it costs a button, not a second toolbar row.
            ComposerEditButton(
                glyph = "↶",
                label = "撤销",
                disabledReason = "没有可撤销的修改",
                enabled = editControls.canUndo,
                onClick = editControls::undo,
            )
            ComposerEditButton(
                glyph = "↷",
                label = "重做",
                disabledReason = "没有可重做的修改",
                enabled = editControls.canRedo,
                onClick = editControls::redo,
            )
            ThreadIconButton(
                contentDescription = "内容操作",
                onClick = { editOpen = true },
                size = ThreadIconButtonSize.Compact,
            ) { Text("✎", style = typography.label, color = colors.inkMuted) }
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }

    if (gridOpen) {
        ComposerToolGridSheet(
            availability = availability,
            onTool = { tool ->
                gridOpen = false
                onTool(tool)
            },
            onDismiss = { gridOpen = false },
        )
    }
    if (editOpen && editControls != null) {
        ComposerEditSheet(
            controls = editControls,
            onDismiss = { editOpen = false },
        )
    }
    if (quickOpen) {
        ComposerQuickPanel(
            availability = availability,
            onTool = { tool ->
                quickOpen = false
                onTool(tool)
            },
            onDismiss = { quickOpen = false },
        )
    }
}

@Composable
private fun ComposerToolButton(
    tool: ComposerTool,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    ThreadIconButton(
        contentDescription = if (selected) "收起${tool.label}" else tool.label,
        onClick = onClick,
        selected = selected,
        size = ThreadIconButtonSize.Compact,
    ) { Text(tool.glyph, style = typography.label, color = colors.ink) }
}

/** Tools shown directly on the rail, in order; everything else is in 更多. */
private fun visibleRailTools(availability: ComposerToolAvailability): List<ComposerTool> =
    buildList {
        if (availability.attachment) add(ComposerTool.Attachment)
        if (availability.media) add(ComposerTool.Media)
        add(ComposerTool.Emoji)
        if (availability.phrases) add(ComposerTool.Phrase)
        if (availability.mention) add(ComposerTool.Mention)
        if (availability.hashtag) add(ComposerTool.Hashtag)
        if (availability.dice) add(ComposerTool.Dice)
    }

/** All available tools grouped by grammar, as the 更多 sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComposerToolGridSheet(
    availability: ComposerToolAvailability,
    onTool: (ComposerTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    ThreadSheetScaffold(title = "工具", onDismiss = onDismiss) {
        ComposerToolGroup.entries.forEach { group ->
            val tools = ComposerTool.entries.filter {
                it.group == group && availability.shows(it) && it != ComposerTool.QuickPanel
            }
            if (tools.isEmpty()) return@forEach
            Text(
                text = group.label,
                style = typography.meta,
                color = colors.inkMuted,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                tools.forEach { tool ->
                    ThreadChip(
                        label = "${tool.glyph} ${tool.label}",
                        selected = false,
                        onClick = { onTool(tool) },
                    )
                }
            }
        }
    }
}

/**
 * Searchable palette over the same tool list (`Ctrl/Cmd+Shift+P` in the reference).
 *
 * The query matches the label and the [ComposerTool.keywords] so both "粗体" and "bold"
 * find 加粗. Applying a tool goes through the same callback as the rail.
 */
@Composable
fun ComposerQuickPanel(
    availability: ComposerToolAvailability,
    onTool: (ComposerTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    var query by remember { mutableStateOf("") }
    val tools = ComposerTool.entries.filter { availability.shows(it) }
    val filtered = remember(query) {
        if (query.isBlank()) {
            tools
        } else {
            val needle = query.trim().lowercase()
            tools.filter {
                it.label.contains(needle, ignoreCase = true) ||
                    it.keywords.contains(needle, ignoreCase = true) ||
                    it.id.contains(needle, ignoreCase = true)
            }
        }
    }
    ThreadSheetScaffold(
        title = "工具面板",
        subtitle = "搜索并插入；Ctrl/⌘+Shift+P",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(COMPOSER_QUICK_PANEL_TAG),
    ) {
        ThreadTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = "搜索工具，如 粗体 / quote / 投票",
            singleLine = true,
            appearance = ThreadTextFieldAppearance.Search,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
            filtered.forEach { tool ->
                ThreadChip(
                    label = "${tool.glyph} ${tool.label}",
                    selected = false,
                    onClick = { onTool(tool) },
                )
            }
            if (filtered.isEmpty()) {
                Text(
                    text = "没有匹配的工具",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

/**
 * Inline autocomplete above the tools: one row of candidates for the open `@`/`#` token.
 *
 * The surface computes the token from the real caret (`composerTriggerQuery`) and only
 * shows this when the source advertised the endpoint. Picking replaces the token with its
 * grammar form (`@name`, `#tag`), never appends at the end of the buffer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerSuggestionBar(
    people: List<ComposerPerson>,
    tags: List<String>,
    onPerson: (ComposerPerson) -> Unit,
    onTag: (String) -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    failure: String? = null,
) {
    if (people.isEmpty() && tags.isEmpty() && failure == null && !loading) return
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag(COMPOSER_SUGGESTIONS_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Text(
            text = when {
                failure != null -> failure
                loading -> "正在搜索…"
                people.isNotEmpty() -> "@"
                else -> "#"
            },
            style = typography.micro,
            color = if (failure != null) colors.danger else colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        people.take(4).forEach { person ->
            ThreadChip(
                label = person.label,
                selected = false,
                onClick = { onPerson(person) },
            )
        }
        tags.take(4).forEach { tag ->
            ThreadChip(
                label = "#$tag",
                selected = false,
                onClick = { onTag(tag) },
            )
        }
    }
}

/**
 * 内容操作: the reference's single 「内容操作」 button, opened as a sheet.
 *
 * `CFluxDo` collects 全选/撤销/恢复/复制/粘贴/剪切 into one toolbar entry precisely because six
 * permanent slots squeezed the formatting buttons off a narrow screen
 * (`CFluxDo/lib/widgets/markdown_editor/content_actions_button.dart:4-13`). This sheet is that
 * menu: every item is disabled on the state that would make it a no-op and states the reason,
 * and the cursor pad sits next to them because it edits the same caret.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComposerEditSheet(
    controls: ComposerEditControls,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    ThreadSheetScaffold(
        title = "内容操作",
        subtitle = "撤销 / 重做 / 剪切 / 复制 / 粘贴 / 光标",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(COMPOSER_EDIT_SHEET_TAG),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadButton(
                onClick = {
                    controls.undo()
                    onDismiss()
                },
                text = "↶ 撤销",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = controls.canUndo,
            )
            ThreadButton(
                onClick = {
                    controls.redo()
                    onDismiss()
                },
                text = "↷ 重做",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = controls.canRedo,
            )
            ThreadButton(
                onClick = {
                    controls.cut()
                    onDismiss()
                },
                text = "✂ 剪切",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = controls.canCut,
            )
            ThreadButton(
                onClick = {
                    controls.copy()
                    onDismiss()
                },
                text = "⧉ 复制",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = controls.canCopy,
            )
            ThreadButton(
                onClick = {
                    controls.paste()
                    onDismiss()
                },
                text = "⎘ 粘贴",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        Text(
            text = if (controls.hasSelection) {
                "已选中 ${controls.selectionLength} 字 · 剪切/复制作用于选中内容"
            } else {
                "未选中文字 · 剪切/复制需要先选中（粘贴按光标位置插入）"
            },
            style = typography.meta,
            color = colors.inkMuted,
        )
        Text(
            text = "光标",
            style = typography.meta,
            color = colors.inkMuted,
        )
        ComposerCaretPad(
            onMove = { move ->
                controls.moveCaret(move)
                onDismiss()
            },
        )
    }
}

/** One glyph button of the edit group; the disabled reason is folded into its description. */
@Composable
private fun ComposerEditButton(
    glyph: String,
    label: String,
    disabledReason: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    ThreadIconButton(
        contentDescription = if (enabled || disabledReason.isEmpty()) label else "$label（$disabledReason）",
        onClick = onClick,
        enabled = enabled,
        size = ThreadIconButtonSize.Compact,
    ) {
        Text(
            text = glyph,
            style = typography.label,
            color = if (enabled) colors.ink else colors.inkDisabled,
        )
    }
}

/** 光标方向键盘: four arrows over the real caret. */
@Composable
internal fun ComposerCaretPad(onMove: (ComposerCaretMove) -> Unit) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.testTag(COMPOSER_CARET_PAD_TAG),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComposerCaretArrow("←", "光标左移一个字符") { onMove(ComposerCaretMove.Left) }
        ComposerCaretArrow("↑", "光标上移一行") { onMove(ComposerCaretMove.Up) }
        ComposerCaretArrow("↓", "光标下移一行") { onMove(ComposerCaretMove.Down) }
        ComposerCaretArrow("→", "光标右移一个字符") { onMove(ComposerCaretMove.Right) }
    }
}

@Composable
private fun ComposerCaretArrow(
    glyph: String,
    label: String,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    ThreadIconButton(
        contentDescription = label,
        onClick = onClick,
        size = ThreadIconButtonSize.Compact,
    ) {
        Text(text = glyph, style = typography.label, color = colors.ink)
    }
}

/** Full-height editor header button, shared by both composers. */
@Composable
fun ComposerFullscreenButton(
    fullscreen: Boolean,
    onClick: () -> Unit,
) {
    ThreadButton(
        onClick = onClick,
        text = if (fullscreen) "退出全屏" else "全屏",
        variant = ThreadButtonVariant.Quiet,
        size = ThreadButtonSize.Compact,
    )
}
