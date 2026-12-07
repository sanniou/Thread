package ai.saniou.thread.v2.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The bounded, burst-coalescing undo stack.
 *
 * These cases pin the two rules the audit row asks for: a run of typing is **one** undo step,
 * and the stack is bounded (no unbounded snapshot list behind a long post).
 */
class ComposerHistoryV2Test {

    private fun snap(text: String, caret: Int = text.length) =
        ComposerSnapshotV2(text, ComposerSelectionV2.caret(caret))

    @Test
    fun typingInsideTheBurstWindowIsOneUndoStep() {
        val history = ComposerHistoryV2(limit = 10)
        history.record(snap(""), snap("你"), typing = true, nowMs = 0)
        history.record(snap("你"), snap("你好"), typing = true, nowMs = 120)
        history.record(snap("你好"), snap("你好世"), typing = true, nowMs = 300)
        history.record(snap("你好世"), snap("你好世界"), typing = true, nowMs = 400)

        assertEquals(1, history.undoDepth)
        // One undo returns to the state the burst started from, not to "你好世".
        assertEquals("", history.undo(snap("你好世界"))?.text)
    }

    @Test
    fun aPauseLongerThanTheWindowOpensANewStep() {
        val history = ComposerHistoryV2(limit = 10)
        history.record(snap(""), snap("你"), typing = true, nowMs = 0)
        history.record(snap("你"), snap("你好"), typing = true, nowMs = 5_000)

        assertEquals(2, history.undoDepth)
        assertEquals("你", history.undo(snap("你好"))?.text)
        assertEquals("", history.undo(snap("你"))?.text)
    }

    @Test
    fun aToolEditIsItsOwnStepEvenInsideTheWindow() {
        val history = ComposerHistoryV2(limit = 10)
        history.record(snap(""), snap("ab"), typing = true, nowMs = 0)
        // Bold is not typing: it must not fold into the keystroke step.
        history.record(snap("ab"), snap("**ab**"), typing = false, nowMs = 50)

        assertEquals(2, history.undoDepth)
        assertEquals("ab", history.undo(snap("**ab**"))?.text)
    }

    @Test
    fun redoReplaysWhatUndoTookBackAndANewEditDropsTheRedoStack() {
        val history = ComposerHistoryV2(limit = 10)
        history.record(snap(""), snap("a"), typing = false, nowMs = 0)
        val undone = history.undo(snap("a"))
        assertEquals("", undone?.text)
        assertEquals(1, history.redoDepth)

        assertEquals("a", history.redo(snap(""))?.text)
        assertEquals(0, history.redoDepth)

        history.undo(snap("a"))
        history.record(snap(""), snap("b"), typing = false, nowMs = 900)
        assertEquals(0, history.redoDepth)
        assertFalse(history.canRedo)
    }

    @Test
    fun theStackIsBoundedAndDropsTheOldestStep() {
        val history = ComposerHistoryV2(limit = 3)
        repeat(10) { index ->
            history.record(snap("v$index"), snap("v${index + 1}"), typing = false, nowMs = index.toLong())
        }

        assertEquals(3, history.undoDepth)
        assertEquals("v9", history.undo(snap("v10"))?.text)
    }

    @Test
    fun undoingNothingIsNotAStep() {
        val history = ComposerHistoryV2(limit = 3)
        assertFalse(history.canUndo)
        assertNull(history.undo(snap("x")))
        assertNull(history.redo(snap("x")))
        // A no-op record (same before/after) never creates an undoable step.
        history.record(snap("x"), snap("x"), typing = true, nowMs = 0)
        assertTrue(!history.canUndo)
    }

    @Test
    fun clearForgetsEverything() {
        val history = ComposerHistoryV2(limit = 3)
        history.record(snap(""), snap("a"), typing = false, nowMs = 0)
        history.undo(snap("a"))
        history.clear()

        assertEquals(0, history.undoDepth)
        assertEquals(0, history.redoDepth)
    }
}
