package ai.saniou.thread.v2.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The cursor-pad / heading / cut kernel, independent of any composition.
 *
 * The pad's contract is "move the real caret, do not re-render text": these cases assert the
 * returned selection only, and every one of them would pass on a text rewrite — which is why
 * `ComposerTextStateHistoryV2Test` also pins the live `TextFieldValue`.
 */
class ComposerCaretAndCutV2Test {

    @Test
    fun oneCharacterStepWalksTheBufferAndStopsAtTheEdges() {
        assertEquals(ComposerSelectionV2.caret(1), composerMoveCaretV2("abc", ComposerSelectionV2.caret(0), ComposerCaretMoveV2.Right))
        assertEquals(ComposerSelectionV2.caret(2), composerMoveCaretV2("abc", ComposerSelectionV2.caret(3), ComposerCaretMoveV2.Left))
        // No wrap-around: at the last offset → stays, at 0 ← stays.
        assertEquals(ComposerSelectionV2.caret(3), composerMoveCaretV2("abc", ComposerSelectionV2.caret(3), ComposerCaretMoveV2.Right))
        assertEquals(ComposerSelectionV2.caret(0), composerMoveCaretV2("abc", ComposerSelectionV2.caret(0), ComposerCaretMoveV2.Left))
    }

    @Test
    fun aSurrogatePairIsOneCharacter() {
        assertEquals(
            ComposerSelectionV2.caret(2),
            composerMoveCaretV2("😀x", ComposerSelectionV2.caret(0), ComposerCaretMoveV2.Right),
        )
        assertEquals(
            ComposerSelectionV2.caret(1),
            composerMoveCaretV2("x😀", ComposerSelectionV2.caret(3), ComposerCaretMoveV2.Left),
        )
        // One more step reaches the start: the pair is never split.
        assertEquals(
            ComposerSelectionV2.caret(0),
            composerMoveCaretV2("x😀", ComposerSelectionV2.caret(1), ComposerCaretMoveV2.Left),
        )
    }

    @Test
    fun oneLineStepKeepsTheColumn() {
        val text = "abc\ndefg\nhi"
        // From "abc" column 2 down to "defg" column 2 → offset 6.
        assertEquals(ComposerSelectionV2.caret(6), composerMoveCaretV2(text, ComposerSelectionV2.caret(2), ComposerCaretMoveV2.Down))
        // Down again lands on "hi": column 2 is that line's end (offset 11), never past it.
        assertEquals(ComposerSelectionV2.caret(11), composerMoveCaretV2(text, ComposerSelectionV2.caret(6), ComposerCaretMoveV2.Down))
    }

    @Test
    fun oneLineStepRefusesInsteadOfTeleporting() {
        val text = "abc\ndef"
        assertEquals(ComposerSelectionV2.caret(1), composerMoveCaretV2(text, ComposerSelectionV2.caret(1), ComposerCaretMoveV2.Up))
        assertEquals(ComposerSelectionV2.caret(5), composerMoveCaretV2(text, ComposerSelectionV2.caret(5), ComposerCaretMoveV2.Down))
    }

    @Test
    fun aSelectionCollapsesToTheEdgeTheStepLeavesFrom() {
        assertEquals(ComposerSelectionV2.caret(1), composerMoveCaretV2("abcdef", ComposerSelectionV2(1, 4), ComposerCaretMoveV2.Left))
        assertEquals(ComposerSelectionV2.caret(4), composerMoveCaretV2("abcdef", ComposerSelectionV2(1, 4), ComposerCaretMoveV2.Right))
        // A backwards drag normalizes first.
        assertEquals(ComposerSelectionV2.caret(1), composerMoveCaretV2("abcdef", ComposerSelectionV2(4, 1), ComposerCaretMoveV2.Left))
    }

    @Test
    fun cutReturnsTheSelectionAndCutsNothingWithoutOne() {
        val cut = composerCutV2("abcdef", ComposerSelectionV2(1, 4))
        assertEquals("bcd", cut?.removed)
        assertEquals("aef", cut?.edit?.text)
        assertEquals(ComposerSelectionV2.caret(1), cut?.edit?.selection)

        assertNull(composerCutV2("abcdef", ComposerSelectionV2.caret(2)))
        assertEquals("", composerSelectedTextV2("abcdef", ComposerSelectionV2.caret(2)))
        assertEquals("bcd", composerSelectedTextV2("abcdef", ComposerSelectionV2(1, 4)))
    }

    @Test
    fun headingSetsTheLevelInsteadOfStackingMarkers() {
        val level1 = composerSetHeadingV2("# 标题", ComposerSelectionV2.caret(0), 1)
        assertEquals("# 标题", level1.text)

        val level3 = composerSetHeadingV2("# 标题", ComposerSelectionV2.caret(3), 3)
        assertEquals("### 标题", level3.text)

        // A plain line gains the marker, and every touched line is rewritten.
        val block = composerSetHeadingV2("第一章\n第二章", ComposerSelectionV2(0, 7), 2)
        assertEquals("## 第一章\n## 第二章", block.text)

        // A hashtag line (#标签, no space) is not a heading and keeps its text.
        assertEquals("## #标签", composerSetHeadingV2("#标签", ComposerSelectionV2.caret(0), 2).text)
    }
}
