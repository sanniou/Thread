package ai.saniou.thread.v2.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlin.time.TimeSource
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** Field grammar: the dock is borderless, the full compose page is boxed. */
enum class ComposerFieldAppearanceV2 { Composer, Boxed }

/**
 * The composer's text buffer plus its caret.
 *
 * Why not `ThreadTextField`: every tool (bold, emoji, mention, phrase, dice, block) has to
 * act on the *real* caret. A `String`-only field has no selection, which is exactly the
 * defect the audit recorded for `composer.emoji` ("insertion appends to end, not at caret").
 * This holder keeps a [TextFieldValue] and offers [apply] for pure edits.
 */
@Stable
class ComposerTextStateV2(
    initialText: String = "",
    historyLimit: Int = COMPOSER_HISTORY_LIMIT_V2,
    /** Monotonic milliseconds; injected so the typing-burst rule is testable. */
    private val nowMs: () -> Long = { ComposerMonotonicClockV2.elapsedMilliseconds() },
) {
    var value by mutableStateOf(TextFieldValue(initialText))
        private set

    private val history = ComposerHistoryV2(historyLimit)

    /**
     * Snapshot-state mirrors of the history stacks.
     *
     * The rail reads [canUndo]/[canRedo] during composition; a plain field would not
     * invalidate those buttons when an edit lands. These are the only copies — the stacks
     * stay the source of truth.
     */
    var undoDepth by mutableIntStateOf(0)
        private set

    var redoDepth by mutableIntStateOf(0)
        private set

    val canUndo: Boolean get() = undoDepth > 0

    val canRedo: Boolean get() = redoDepth > 0

    /**
     * The selection a tool must act on.
     *
     * A rail button or a sheet takes focus, and a `BasicTextField` collapses its selection to
     * the caret when that happens. Without this memory, "select a word, press 加粗" would wrap
     * the empty caret instead — the same class of bug as appending at the end. The memory is
     * refreshed on every real selection and dropped the moment the text changes, so it can
     * never wrap a range the reader has since typed over.
     */
    private var lastRange: TextRange? = null

    val text: String get() = value.text

    val selection: ComposerSelectionV2
        get() {
            val live = value.selection
            val range = if (live.collapsed) lastRange ?: live else live
            return ComposerSelectionV2(range.start, range.end)
        }

    fun onValueChange(next: TextFieldValue) {
        // A selection-only change (drag, shift+arrow, "select all") is not an undo step: undoing
        // it would visibly restore the same text and just move the caret back.
        if (next.text != value.text) {
            val before = snapshot()
            val typing = isTypingStepV2(value, next)
            lastRange = if (next.selection.collapsed) null else next.selection
            record(before, snapshot(next), typing = typing)
        } else if (!next.selection.collapsed) {
            lastRange = next.selection
        }
        value = next
    }

    /** Applies one pure edit and places the caret where the edit said it belongs. */
    fun apply(edit: ComposerTextEditV2) {
        val before = snapshot()
        lastRange = null
        val selection = edit.selection.coerceIn(edit.text.length)
        val next = TextFieldValue(
            text = edit.text,
            selection = TextRange(selection.start, selection.end),
        )
        record(
            before = before,
            after = ComposerSnapshotV2(next.text, ComposerSelectionV2(selection.start, selection.end)),
            typing = false,
        )
        value = next
    }

    /**
     * 撤销: restores the buffer and caret of the previous step.
     *
     * Returns false when there is nothing to undo, so the caller can skip the draft write and
     * the button can be disabled on the same predicate.
     */
    fun undo(): Boolean {
        val restored = history.undo(snapshot()) ?: return false
        restore(restored)
        return true
    }

    /** 重做: re-applies the step [undo] took back. False when the redo stack is empty. */
    fun redo(): Boolean {
        val restored = history.redo(snapshot()) ?: return false
        restore(restored)
        return true
    }

    /**
     * The cursor pad: moves the *real* `TextFieldValue.selection`, never a re-rendered text.
     *
     * Not recorded as an edit — a caret move changes no characters and must not become an
     * undo step. It does close the open typing burst, though: after the reader moves the
     * caret, the next keystroke deserves its own step.
     */
    fun moveCaret(move: ComposerCaretMoveV2): Boolean {
        val next = composerMoveCaretV2(value.text, selection, move)
        history.closeBurst()
        if (next == selection) return false
        lastRange = null
        value = TextFieldValue(
            text = value.text,
            selection = TextRange(next.start, next.end),
        )
        return true
    }

    /** 剪切: strips the selection, returning the removed text (null for a caret). */
    fun cut(): String? {
        val cut = composerCutV2(value.text, selection) ?: return null
        apply(cut.edit)
        return cut.removed
    }

    /**
     * 粘贴: inserts [snippet] at the caret, replacing the selection.
     *
     * The same insertion rule every tool uses ([composerInsertV2]), so a paste lands where the
     * caret is instead of at the end of the buffer.
     */
    fun paste(snippet: String) {
        if (snippet.isEmpty()) return
        apply(composerInsertV2(value.text, selection, snippet))
    }

    private fun snapshot(): ComposerSnapshotV2 =
        ComposerSnapshotV2(value.text, ComposerSelectionV2(value.selection.start, value.selection.end))

    private fun snapshot(next: TextFieldValue): ComposerSnapshotV2 =
        ComposerSnapshotV2(next.text, ComposerSelectionV2(next.selection.start, next.selection.end))

    private fun record(before: ComposerSnapshotV2, after: ComposerSnapshotV2, typing: Boolean) {
        history.record(before, after, typing = typing, nowMs = nowMs())
        undoDepth = history.undoDepth
        redoDepth = history.redoDepth
    }

    private fun restore(snapshot: ComposerSnapshotV2) {
        val range = snapshot.selection.coerceIn(snapshot.text.length)
        lastRange = null
        value = TextFieldValue(
            text = snapshot.text,
            selection = TextRange(range.start, range.end),
        )
        undoDepth = history.undoDepth
        redoDepth = history.redoDepth
    }

    /**
     * Adopts a text the reducer changed (draft restore, clear, model edit).
     *
     * The caret is clamped rather than reset so an unrelated state update does not jump the
     * caret to the end while the reader is typing.
     */
    fun sync(text: String) {
        if (text == value.text) return
        lastRange = null
        // An external replacement (the 编辑 prefill, a restored draft, the reducer clearing the
        // buffer) is not something the reader typed: undo must not resurrect it.
        history.clear()
        undoDepth = 0
        redoDepth = 0
        val start = value.selection.start.coerceIn(0, text.length)
        val end = value.selection.end.coerceIn(0, text.length)
        value = TextFieldValue(text = text, selection = TextRange(start, end))
    }
}

@Composable
fun rememberComposerTextStateV2(text: String): ComposerTextStateV2 {
    val state = remember { ComposerTextStateV2(text) }
    LaunchedEffect(text) { state.sync(text) }
    return state
}

/**
 * One composer input with a real caret and selection.
 *
 * [onValueChange] receives the whole new value (text + selection) so the surface can decide
 * whether an autocomplete trigger opened; [onTextChange] is the plain text for the reducer's
 * draft autosave. Both are called together by the field.
 */
@Composable
fun ComposerFieldV2(
    state: ComposerTextStateV2,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    label: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    appearance: ComposerFieldAppearanceV2 = ComposerFieldAppearanceV2.Composer,
    error: String? = null,
    minHeight: Int = 44,
    maxHeight: Int = 160,
    imeAction: ImeAction = ImeAction.Default,
    contentDescription: String? = null,
    /** Extra modifiers for the inner text field (test tags, focus, IME actions). */
    fieldModifier: Modifier = Modifier,
    onValueChange: ((ComposerTextStateV2) -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)
    val shape = RoundedCornerShape(radii.sm)
    val fill = when {
        !enabled -> Color.Transparent
        appearance == ComposerFieldAppearanceV2.Composer ->
            if (hovered) colors.surfaceSunken else Color.Transparent

        else -> if (hovered) colors.surfaceSunken else colors.surface
    }
    val borderColor = when {
        error != null -> colors.danger
        focused -> colors.accent
        appearance == ComposerFieldAppearanceV2.Composer -> Color.Transparent
        else -> colors.controlLine
    }
    val textStyle = typography.postBody.copy(
        color = if (enabled) colors.ink else colors.inkDisabled,
    )

    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = typography.meta,
                color = if (error != null) colors.danger else colors.inkSecondary,
                maxLines = 1,
                modifier = Modifier.padding(bottom = spacing.s1),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadMinTouchTargetV2)
                .padding(vertical = 1.dp)
                .threadFocusRingV2(
                    visible = keyboardFocus,
                    cornerRadius = radii.sm,
                    color = colors.focusRing,
                )
                .clip(shape)
                .background(fill)
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(1.dp, borderColor, shape)
                    } else {
                        Modifier
                    },
                )
                .hoverable(interactionSource = interactionSource, enabled = enabled)
                .padding(horizontal = spacing.s3, vertical = spacing.s2),
        ) {
            if (state.text.isEmpty() && placeholder != null) {
                Text(
                    text = placeholder,
                    style = textStyle.copy(color = colors.inkMuted),
                    maxLines = if (singleLine) 1 else 2,
                )
            }
            BasicTextField(
                value = state.value,
                onValueChange = { next ->
                    state.onValueChange(next)
                    onTextChange(next.text)
                    onValueChange?.invoke(state)
                },
                modifier = fieldModifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight.dp, max = maxHeight.dp)
                    .semantics {
                        if (error != null) error(error)
                        if (contentDescription != null) this.contentDescription = contentDescription
                    },
                enabled = enabled,
                textStyle = textStyle,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                interactionSource = interactionSource,
                cursorBrush = SolidColor(colors.accent),
            )
        }
        if (error != null) {
            Text(
                text = error,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s1),
            )
        }
    }
}

/**
 * True when [from] → [to] is a character-level typing step.
 *
 * One character inserted or removed with a collapsed caret is what a burst is made of. A
 * selection replacement, a paste, an IME composition commit and a tool edit all fail this
 * test, so they close the burst and each keeps its own undo step.
 */
private fun isTypingStepV2(from: TextFieldValue, to: TextFieldValue): Boolean {
    if (!to.selection.collapsed) return false
    val delta = to.text.length - from.text.length
    return delta == 1 || delta == -1
}

/** Monotonic clock for the undo burst window; no wall-clock dependency. */
private object ComposerMonotonicClockV2 {
    private val origin = TimeSource.Monotonic.markNow()

    fun elapsedMilliseconds(): Long = origin.elapsedNow().inWholeMilliseconds
}
