package ai.saniou.thread.feature.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember

/**
 * The composer's 内容操作 group: undo / redo / 剪切 / 复制 / 粘贴 plus the cursor pad.
 *
 * One object per composer surface, because every action has to change the *same* buffer the
 * field renders: undo restores a snapshot into [ComposerTextState], the pad moves the real
 * `TextFieldValue.selection`, and cut/paste go through the same insertion rule as the tools.
 *
 * Enablement is derived, never stored:
 * - 撤销 / 重做 follow the bounded history (`ComposerHistory`), so a fresh composer has
 *   both disabled — no always-enabled control;
 * - 复制 / 剪切 require a non-collapsed selection. That is the reference's own rule
 *   (`CFluxDo/lib/widgets/markdown_editor/content_actions_button.dart:13,35` — "复制/剪切随
 *   选区启用"), and it is also the only rule that cannot silently copy the whole body;
 * - 粘贴 is always enabled: it is a read, and an empty clipboard inserts nothing.
 */
@Stable
class ComposerEditControls(
    val textState: ComposerTextState,
    private val clipboard: ComposerClipboard,
) {
    /** Set by [rememberComposerEditControls]; the surface's draft write. */
    internal var onTextChange: (String) -> Unit = {}

    /**
     * Set by [rememberComposerEditControls].
     *
     * Receives the platform's refusal reason, or null when the clipboard accepted the write —
     * so a stale 「剪贴板被锁定」 cannot outlive the failure it described.
     */
    internal var onClipboardFeedback: (String?) -> Unit = {}

    val canUndo: Boolean get() = textState.canUndo

    val canRedo: Boolean get() = textState.canRedo

    val hasSelection: Boolean get() = !textState.selection.isCollapsed

    val canCopy: Boolean get() = hasSelection

    val canCut: Boolean get() = hasSelection

    val selectionLength: Int
        get() = textState.selection.let { it.normalizedEnd - it.normalizedStart }

    fun undo() {
        if (textState.undo()) onTextChange(textState.text)
    }

    fun redo() {
        if (textState.redo()) onTextChange(textState.text)
    }

    /**
     * 复制 with a selection only.
     *
     * A refusal from the clipboard becomes [onClipboardFeedback] — the button never claims a
     * copy the platform did not perform.
     */
    fun copy() {
        val selected = composerSelectedText(textState.text, textState.selection)
        if (selected.isEmpty()) return
        val result = clipboard.copyText(selected)
        onClipboardFeedback(result.exceptionOrNull()?.message ?: if (result.isSuccess) null else "剪贴板不可用")
    }

    /**
     * 剪切: copy first, delete only when the clipboard took the text.
     *
     * Deleting before the copy lands would lose the reader's text on a locked clipboard, which
     * is exactly the failure the row asks to make visible.
     */
    fun cut() {
        val selected = composerSelectedText(textState.text, textState.selection)
        if (selected.isEmpty()) return
        val result = clipboard.copyText(selected)
        if (result.isFailure) {
            onClipboardFeedback(result.exceptionOrNull()?.message ?: "剪贴板不可用")
            return
        }
        onClipboardFeedback(null)
        textState.cut()
        onTextChange(textState.text)
    }

    /**
     * 粘贴 at the caret, replacing the current selection.
     *
     * An empty clipboard is not an error: nothing is inserted and nothing is reported.
     */
    fun paste() {
        val result = clipboard.readText()
        if (result.isFailure) {
            onClipboardFeedback(result.exceptionOrNull()?.message ?: "剪贴板不可用")
            return
        }
        val snippet = result.getOrNull().orEmpty()
        if (snippet.isEmpty()) return
        onClipboardFeedback(null)
        textState.paste(snippet)
        onTextChange(textState.text)
    }

    /** One cursor-pad step. A caret move changes no text, so no draft write happens. */
    fun moveCaret(move: ComposerCaretMove) {
        textState.moveCaret(move)
    }
}

/**
 * Builds the controls for one composer surface.
 *
 * The two callbacks are assigned on every composition (they capture the latest reducer
 * dispatch) while the object itself survives recomposition, so a button click never holds a
 * stale lambda.
 */
@Composable
fun rememberComposerEditControls(
    textState: ComposerTextState,
    clipboard: ComposerClipboard,
    onTextChange: (String) -> Unit,
    onClipboardFeedback: (String?) -> Unit,
): ComposerEditControls {
    val controls = remember(textState, clipboard) { ComposerEditControls(textState, clipboard) }
    controls.onTextChange = onTextChange
    controls.onClipboardFeedback = onClipboardFeedback
    return controls
}
