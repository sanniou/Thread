package ai.saniou.thread.v2.compose

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 撤销/重做/光标/剪切/粘贴 at the holder level.
 *
 * These assertions read the **real** `TextFieldValue` after one action, so a button that only
 * re-rendered or that edited a shadow copy fails here — the same class of defect the audit
 * recorded for the emoji tool.
 */
class ComposerTextStateHistoryV2Test {

    /** A clock the test moves by hand, so the burst window is deterministic. */
    private class Clock {
        var now: Long = 0L

        fun tick(millis: Long) {
            now += millis
        }
    }

    private fun state(initial: String, clock: Clock) =
        ComposerTextStateV2(initialText = initial, nowMs = { clock.now })

    @Test
    fun undoRestoresTheTextAndTheCaretAndRedoReplaysIt() {
        val clock = Clock()
        val state = state("", clock)

        state.onValueChange(TextFieldValue("你", TextRange(1, 1)))
        clock.tick(1_000)
        state.onValueChange(TextFieldValue("你好", TextRange(2, 2)))

        assertTrue(state.canUndo)
        assertFalse(state.canRedo)

        assertTrue(state.undo())
        assertEquals("你", state.text)
        assertEquals(ComposerSelectionV2.caret(1), state.selection)
        assertTrue(state.canRedo)

        assertTrue(state.redo())
        assertEquals("你好", state.text)
        assertEquals(ComposerSelectionV2.caret(2), state.selection)
    }

    @Test
    fun aTypingBurstIsOneUndoAndAnEmptyHistoryCannotUndo() {
        val clock = Clock()
        val state = state("", clock)
        assertFalse(state.canUndo)
        assertFalse(state.undo())

        state.onValueChange(TextFieldValue("a"))
        clock.tick(100)
        state.onValueChange(TextFieldValue("ab"))
        clock.tick(100)
        state.onValueChange(TextFieldValue("abc"))

        assertTrue(state.undo())
        assertEquals("", state.text)
        assertFalse(state.canUndo)
    }

    @Test
    fun anExternalReplacementClearsTheHistory() {
        val clock = Clock()
        val state = state("", clock)
        state.onValueChange(TextFieldValue("我写的"))
        assertTrue(state.canUndo)

        // 引用 / 编辑 prefill: the reducer hands the composer a whole new body.
        state.sync("> 引用自 2 楼\n\n")

        assertEquals("> 引用自 2 楼\n\n", state.text)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
    }

    @Test
    fun theCursorPadMovesTheRealCaretByOneCharacterAndOneLine() {
        val state = state("abc\ndef", Clock())
        state.onValueChange(TextFieldValue("abc\ndef", TextRange(1, 1)))

        assertTrue(state.moveCaret(ComposerCaretMoveV2.Right))
        assertEquals(ComposerSelectionV2.caret(2), state.selection)

        assertTrue(state.moveCaret(ComposerCaretMoveV2.Down))
        // Column 2 on the second line: "abc\ndef" → offset 6.
        assertEquals(ComposerSelectionV2.caret(6), state.selection)

        assertTrue(state.moveCaret(ComposerCaretMoveV2.Up))
        assertEquals(ComposerSelectionV2.caret(2), state.selection)

        assertTrue(state.moveCaret(ComposerCaretMoveV2.Left))
        assertEquals(ComposerSelectionV2.caret(1), state.selection)

        // At the first line/first character the pad refuses instead of teleporting.
        state.moveCaret(ComposerCaretMoveV2.Left)
        assertEquals(ComposerSelectionV2.caret(0), state.selection)
        assertFalse(state.moveCaret(ComposerCaretMoveV2.Up))
    }

    @Test
    fun anEmojiIsOneCharacterForThePad() {
        val state = state("😀x", Clock())
        state.onValueChange(TextFieldValue("😀x", TextRange(0, 0)))

        state.moveCaret(ComposerCaretMoveV2.Right)
        assertEquals(ComposerSelectionV2.caret(2), state.selection)
    }

    @Test
    fun thePadCollapsesASelectionToItsEdgeInsteadOfDeletingIt() {
        val state = state("abcdef", Clock())
        state.onValueChange(TextFieldValue("abcdef", TextRange(1, 4)))

        state.moveCaret(ComposerCaretMoveV2.Left)
        assertEquals(ComposerSelectionV2.caret(1), state.selection)
        assertEquals("abcdef", state.text)
    }

    @Test
    fun pasteInsertsAtTheCaretAndReplacesTheSelection() {
        val state = state("ab", Clock())
        state.onValueChange(TextFieldValue("ab", TextRange(0, 1)))
        state.paste("你")
        assertEquals("你b", state.text)
        assertEquals(ComposerSelectionV2.caret(1), state.selection)

        // A collapsed caret inserts, never appends.
        state.onValueChange(TextFieldValue("你b", TextRange(0, 0)))
        state.paste("-")
        assertEquals("-你b", state.text)
    }

    @Test
    fun cutReturnsTheRemovedTextAndIsUndoable() {
        val state = state("abcdef", Clock())
        state.onValueChange(TextFieldValue("abcdef", TextRange(1, 4)))

        assertEquals("bcd", state.cut())
        assertEquals("aef", state.text)
        assertEquals(ComposerSelectionV2.caret(1), state.selection)

        assertTrue(state.undo())
        assertEquals("abcdef", state.text)
        // The step remembers the range the cut acted on, so a second cut needs no re-select.
        assertEquals(ComposerSelectionV2(1, 4), state.selection)
    }

    @Test
    fun cuttingACaretIsRefused() {
        val state = state("abc", Clock())
        state.onValueChange(TextFieldValue("abc", TextRange(1, 1)))

        assertNull(state.cut())
        assertEquals("abc", state.text)
        assertNull(composerCutV2("abc", ComposerSelectionV2.caret(1)))
    }
}
