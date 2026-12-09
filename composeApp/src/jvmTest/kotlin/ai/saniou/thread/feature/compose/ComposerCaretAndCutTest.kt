package ai.saniou.thread.feature.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The cursor-pad / heading / cut kernel, independent of any composition.
 *
 * The pad's contract is "move the real caret, do not re-render text": these cases assert the
 * returned selection only, and every one of them would pass on a text rewrite — which is why
 * `ComposerTextStateHistoryTest` also pins the live `TextFieldValue`.
 */
class ComposerCaretAndCutTest {

    @Test
    fun oneCharacterStepWalksTheBufferAndStopsAtTheEdges() {
        assertEquals(ComposerSelection.caret(1), composerMoveCaret("abc", ComposerSelection.caret(0), ComposerCaretMove.Right))
        assertEquals(ComposerSelection.caret(2), composerMoveCaret("abc", ComposerSelection.caret(3), ComposerCaretMove.Left))
        // No wrap-around: at the last offset → stays, at 0 ← stays.
        assertEquals(ComposerSelection.caret(3), composerMoveCaret("abc", ComposerSelection.caret(3), ComposerCaretMove.Right))
        assertEquals(ComposerSelection.caret(0), composerMoveCaret("abc", ComposerSelection.caret(0), ComposerCaretMove.Left))
    }

    @Test
    fun aSurrogatePairIsOneCharacter() {
        assertEquals(
            ComposerSelection.caret(2),
            composerMoveCaret("😀x", ComposerSelection.caret(0), ComposerCaretMove.Right),
        )
        assertEquals(
            ComposerSelection.caret(1),
            composerMoveCaret("x😀", ComposerSelection.caret(3), ComposerCaretMove.Left),
        )
        // One more step reaches the start: the pair is never split.
        assertEquals(
            ComposerSelection.caret(0),
            composerMoveCaret("x😀", ComposerSelection.caret(1), ComposerCaretMove.Left),
        )
    }

    @Test
    fun oneLineStepKeepsTheColumn() {
        val text = "abc\ndefg\nhi"
        // From "abc" column 2 down to "defg" column 2 → offset 6.
        assertEquals(ComposerSelection.caret(6), composerMoveCaret(text, ComposerSelection.caret(2), ComposerCaretMove.Down))
        // Down again lands on "hi": column 2 is that line's end (offset 11), never past it.
        assertEquals(ComposerSelection.caret(11), composerMoveCaret(text, ComposerSelection.caret(6), ComposerCaretMove.Down))
    }

    @Test
    fun oneLineStepRefusesInsteadOfTeleporting() {
        val text = "abc\ndef"
        assertEquals(ComposerSelection.caret(1), composerMoveCaret(text, ComposerSelection.caret(1), ComposerCaretMove.Up))
        assertEquals(ComposerSelection.caret(5), composerMoveCaret(text, ComposerSelection.caret(5), ComposerCaretMove.Down))
    }

    @Test
    fun aSelectionCollapsesToTheEdgeTheStepLeavesFrom() {
        assertEquals(ComposerSelection.caret(1), composerMoveCaret("abcdef", ComposerSelection(1, 4), ComposerCaretMove.Left))
        assertEquals(ComposerSelection.caret(4), composerMoveCaret("abcdef", ComposerSelection(1, 4), ComposerCaretMove.Right))
        // A backwards drag normalizes first.
        assertEquals(ComposerSelection.caret(1), composerMoveCaret("abcdef", ComposerSelection(4, 1), ComposerCaretMove.Left))
    }

    @Test
    fun cutReturnsTheSelectionAndCutsNothingWithoutOne() {
        val cut = composerCut("abcdef", ComposerSelection(1, 4))
        assertEquals("bcd", cut?.removed)
        assertEquals("aef", cut?.edit?.text)
        assertEquals(ComposerSelection.caret(1), cut?.edit?.selection)

        assertNull(composerCut("abcdef", ComposerSelection.caret(2)))
        assertEquals("", composerSelectedText("abcdef", ComposerSelection.caret(2)))
        assertEquals("bcd", composerSelectedText("abcdef", ComposerSelection(1, 4)))
    }

    @Test
    fun headingSetsTheLevelInsteadOfStackingMarkers() {
        val level1 = composerSetHeading("# 标题", ComposerSelection.caret(0), 1)
        assertEquals("# 标题", level1.text)

        val level3 = composerSetHeading("# 标题", ComposerSelection.caret(3), 3)
        assertEquals("### 标题", level3.text)

        // A plain line gains the marker, and every touched line is rewritten.
        val block = composerSetHeading("第一章\n第二章", ComposerSelection(0, 7), 2)
        assertEquals("## 第一章\n## 第二章", block.text)

        // A hashtag line (#标签, no space) is not a heading and keeps its text.
        assertEquals("## #标签", composerSetHeading("#标签", ComposerSelection.caret(0), 2).text)
    }
}
