package ai.saniou.thread.feature.compose

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.time.TimeSource

/**
 * The composer's text buffer plus its caret.
 *
 * Why not `ThreadTextField`: every tool (bold, emoji, mention, phrase, dice, block) has to
 * act on the *real* caret. A `String`-only field has no selection, which is exactly the
 * defect the audit recorded for `composer.emoji` ("insertion appends to end, not at caret").
 * This holder keeps a [TextFieldValue] and offers [apply] for pure edits.
 */
@Stable
class ComposerTextState(
    initialText: String = "",
    historyLimit: Int = COMPOSER_HISTORY_LIMIT,
    /** Monotonic milliseconds; injected so the typing-burst rule is testable. */
    private val nowMs: () -> Long = { ComposerMonotonicClock.elapsedMilliseconds() },
) {
    var value by mutableStateOf(TextFieldValue(initialText))
        private set

    private val history = ComposerHistory(historyLimit)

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

    val selection: ComposerSelection
        get() {
            val live = value.selection
            val range = if (live.collapsed) lastRange ?: live else live
            return ComposerSelection(range.start, range.end)
        }

    fun onValueChange(next: TextFieldValue) {
        // A selection-only change (drag, shift+arrow, "select all") is not an undo step: undoing
        // it would visibly restore the same text and just move the caret back.
        if (next.text != value.text) {
            val before = snapshot()
            val typing = isTypingStep(value, next)
            lastRange = if (next.selection.collapsed) null else next.selection
            record(before, snapshot(next), typing = typing)
        } else if (!next.selection.collapsed) {
            lastRange = next.selection
        }
        value = next
    }

    /** Applies one pure edit and places the caret where the edit said it belongs. */
    fun apply(edit: ComposerTextEdit) {
        val before = snapshot()
        lastRange = null
        val selection = edit.selection.coerceIn(edit.text.length)
        val next = TextFieldValue(
            text = edit.text,
            selection = TextRange(selection.start, selection.end),
        )
        record(
            before = before,
            after = ComposerSnapshot(next.text, ComposerSelection(selection.start, selection.end)),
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
    fun moveCaret(move: ComposerCaretMove): Boolean {
        val next = composerMoveCaret(value.text, selection, move)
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
        val cut = composerCut(value.text, selection) ?: return null
        apply(cut.edit)
        return cut.removed
    }

    /**
     * 粘贴: inserts [snippet] at the caret, replacing the selection.
     *
     * The same insertion rule every tool uses ([composerInsert]), so a paste lands where the
     * caret is instead of at the end of the buffer.
     */
    fun paste(snippet: String) {
        if (snippet.isEmpty()) return
        apply(composerInsert(value.text, selection, snippet))
    }

    private fun snapshot(): ComposerSnapshot =
        ComposerSnapshot(value.text, ComposerSelection(value.selection.start, value.selection.end))

    private fun snapshot(next: TextFieldValue): ComposerSnapshot =
        ComposerSnapshot(next.text, ComposerSelection(next.selection.start, next.selection.end))

    private fun record(before: ComposerSnapshot, after: ComposerSnapshot, typing: Boolean) {
        history.record(before, after, typing = typing, nowMs = nowMs())
        undoDepth = history.undoDepth
        redoDepth = history.redoDepth
    }

    private fun restore(snapshot: ComposerSnapshot) {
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

/**
 * True when [from] → [to] is a character-level typing step.
 *
 * One character inserted or removed with a collapsed caret is what a burst is made of. A
 * selection replacement, a paste, an IME composition commit and a tool edit all fail this
 * test, so they close the burst and each keeps its own undo step.
 */
private fun isTypingStep(from: TextFieldValue, to: TextFieldValue): Boolean {
    if (!to.selection.collapsed) return false
    val delta = to.text.length - from.text.length
    return delta == 1 || delta == -1
}

/** Monotonic clock for the undo burst window; no wall-clock dependency. */
private object ComposerMonotonicClock {
    private val origin = TimeSource.Monotonic.markNow()

    fun elapsedMilliseconds(): Long = origin.elapsedNow().inWholeMilliseconds
}
