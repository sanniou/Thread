package ai.saniou.thread.feature.compose

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme

internal const val COMPOSER_DICE_TAG = "thread-composer-dice"
internal const val COMPOSER_PHRASES_TAG = "thread-composer-phrases"

/**
 * Dice range dialog: `[a,b]`, or `[n]` when one side is zero (lightdao's grammar).
 *
 * The steppers are ±1/10/100/1000 like the reference; values are clamped to 0..9999 so a
 * stuck key cannot emit a 40-digit token. The snippet goes into the buffer at the caret via
 * the ordinary insertion path.
 */
@Composable
fun ComposerDiceSheet(
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    var start by remember { mutableStateOf(1) }
    var end by remember { mutableStateOf(100) }

    ThreadSheetScaffold(
        title = "骰子",
        subtitle = "插入 [$start,$end]；一侧为 0 时插入单值",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(COMPOSER_DICE_TAG),
        actions = {
            ThreadButton(
                onClick = {
                    onInsert(composerDiceSnippet(start, end))
                    onDismiss()
                },
                text = "插入",
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        DiceRow(
            label = "起点",
            value = start,
            onChange = { start = it.coerceIn(0, DICE_MAX) },
        )
        DiceRow(
            label = "终点",
            value = end,
            onChange = { end = it.coerceIn(0, DICE_MAX) },
        )
        Text(
            text = "插入内容：${composerDiceSnippet(start, end)}",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(top = spacing.s2),
        )
    }
}

@Composable
private fun DiceRow(label: String, value: Int, onChange: (Int) -> Unit) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = typography.meta,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(end = spacing.s2, top = spacing.s2),
        )
        listOf(-1000, -100, -10, -1).forEach { delta ->
            ThreadChip(label = "$delta", selected = false, onClick = { onChange(value + delta) })
        }
        Text(
            text = value.toString(),
            style = typography.numeric,
            color = ThreadTheme.colors.ink,
        )
        listOf(1, 10, 100, 1000).forEach { delta ->
            ThreadChip(label = "+$delta", selected = false, onClick = { onChange(value + delta) })
        }
    }
}

/**
 * The phrase library: tap inserts at the caret, long-press drag reorders, 管理 edits/deletes.
 *
 * The grid is the reference's `SliverReorderableGrid` behaviour without a new dependency:
 * a long press starts a horizontal drag and crossing one cell moves the phrase one slot.
 * Every mutation goes through [ComposerPhraseLibrary] (pure) and is reported once, so the
 * caller persists exactly what is on screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerPhrasePanel(
    library: ComposerPhraseLibrary,
    onLibraryChange: (ComposerPhraseLibrary) -> Unit,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    var manage by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editorText by remember { mutableStateOf("") }

    ThreadSheetScaffold(
        title = "短语",
        subtitle = "点击插入，长按拖动排序",
        onDismiss = onDismiss,
        modifier = Modifier.testTag(COMPOSER_PHRASES_TAG),
        actions = {
            ThreadButton(
                onClick = { manage = !manage },
                text = if (manage) "结束" else "自定义",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = {
                    onLibraryChange(library.reset())
                    editingId = null
                    editorText = ""
                },
                text = "重置",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            library.phrases.forEachIndexed { index, phrase ->
                PhraseCell(
                    phrase = phrase,
                    manage = manage,
                    onInsert = {
                        onInsert(phrase.text)
                        manage = false
                    },
                    onEdit = {
                        editingId = phrase.id
                        editorText = phrase.text
                    },
                    onDelete = { onLibraryChange(library.remove(phrase.id)) },
                    onMove = { direction ->
                        onLibraryChange(library.move(index, index + direction))
                    },
                )
            }
        }
        if (manage) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadTextField(
                    value = editorText,
                    onValueChange = { editorText = it },
                    placeholder = "输入新短语",
                    singleLine = false,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = {
                        val id = editingId
                        onLibraryChange(
                            if (id == null) {
                                library.add(editorText)
                            } else {
                                library.update(id, editorText)
                            },
                        )
                        editingId = null
                        editorText = ""
                    },
                    text = if (editingId == null) "添加" else "保存",
                    size = ThreadButtonSize.Compact,
                    enabled = editorText.isNotBlank(),
                )
            }
        }
        Text(
            text = "共 ${library.phrases.size} 条 · 自定 ${library.custom.size} 条",
            style = typography.micro,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun PhraseCell(
    phrase: ComposerPhrase,
    manage: Boolean,
    onInsert: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
) {
    // The drag gesture outlives a recomposition (it is keyed by phrase id, not by index);
    // remembering the latest callback is what keeps a multi-step drag from using a stale index.
    val latestMove by rememberUpdatedState(onMove)
    ThreadChip(
        label = phrase.text,
        selected = false,
        onClick = { if (manage) onEdit() else onInsert() },
        onDismiss = onDelete.takeIf { manage && phrase.custom },
        dismissContentDescription = "删除短语",
        modifier = Modifier.pointerInput(phrase.id, manage) {
            if (!manage) return@pointerInput
            var accumulated = 0f
            detectDragGesturesAfterLongPress(
                onDragEnd = { accumulated = 0f },
                onDragCancel = { accumulated = 0f },
                onDrag = { change, amount ->
                    change.consume()
                    accumulated += amount.x
                    when {
                        accumulated > PHRASE_DRAG_STEP_PX -> {
                            latestMove(1)
                            accumulated = 0f
                        }

                        accumulated < -PHRASE_DRAG_STEP_PX -> {
                            latestMove(-1)
                            accumulated = 0f
                        }
                    }
                },
            )
        },
    )
}

/** One horizontal cell of drag distance (the reference moves one slot per 48 dp). */
private const val PHRASE_DRAG_STEP_PX = 48f

private const val DICE_MAX = 9_999
