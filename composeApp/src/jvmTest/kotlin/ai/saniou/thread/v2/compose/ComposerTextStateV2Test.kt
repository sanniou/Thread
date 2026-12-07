package ai.saniou.thread.v2.compose

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The field's selection memory.
 *
 * A toolbar button or a sheet takes focus, and a `BasicTextField` collapses its selection to
 * the caret at that moment. Acting on the collapsed value would wrap the caret — the same
 * class of defect as the audit's "emoji appends to the end". These rules keep the reader's
 * real selection alive across that hand-off and drop it the moment the text changes.
 */
class ComposerTextStateV2Test {

    @Test
    fun aCollapsedSelectionRemembersTheRangeItCameFrom() {
        val state = ComposerTextStateV2("你好世界")
        state.onValueChange(TextFieldValue("你好世界", TextRange(1, 3)))
        // Focus moving to the sheet collapses the live selection.
        state.onValueChange(TextFieldValue("你好世界", TextRange(3, 3)))

        assertEquals(ComposerSelectionV2(1, 3), state.selection)
        // Indices 1..3 are 好世 — the remembered range, not the collapsed caret at 3.
        assertEquals("你**好世**界", composerApplyToolV2(ComposerToolV2.Bold, state.text, state.selection)?.text)
    }

    @Test
    fun typingDropsTheRememberedRange() {
        val state = ComposerTextStateV2("你好世界")
        state.onValueChange(TextFieldValue("你好世界", TextRange(1, 3)))
        state.onValueChange(TextFieldValue("你好新世界", TextRange(3, 3)))

        // The old range pointed into text that no longer exists at those offsets.
        assertEquals(ComposerSelectionV2.caret(3), state.selection)
    }

    @Test
    fun applyingAnEditForgetsTheOldRange() {
        val state = ComposerTextStateV2("ab")
        state.onValueChange(TextFieldValue("ab", TextRange(0, 2)))
        val edit = composerApplyToolV2(ComposerToolV2.Bold, state.text, state.selection)
        state.apply(edit!!)

        assertEquals("**ab**", state.text)
        // The wrap keeps the word selected so a second tool can stack on it; the stale
        // (0,2) range must not survive as the "current" selection.
        assertEquals(ComposerSelectionV2(2, 4), state.selection)
    }
}
