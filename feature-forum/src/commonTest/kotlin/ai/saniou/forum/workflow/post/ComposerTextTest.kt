package ai.saniou.forum.workflow.post

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Pure value-type tests for [ComposerText]: they run without Compose, a holder or a reducer,
 * which is only possible because the composer state no longer uses `TextFieldValue`.
 */
class ComposerTextTest {

    @Test
    fun emptyHasNoTextAndCollapsedSelection() {
        val empty = ComposerText.Empty

        assertEquals("", empty.text)
        assertEquals(0, empty.selectionStart)
        assertEquals(0, empty.selectionEnd)
        assertTrue(empty.isCollapsed)
    }

    @Test
    fun factoryDefaultsPlaceTheCaretAtTheEnd() {
        val text = ComposerText.of("hello")

        assertEquals("hello", text.text)
        assertEquals(5, text.selectionStart)
        assertEquals(5, text.selectionEnd)
        assertEquals(5, text.cursor)
    }

    @Test
    fun factoryClampsSelectionEdgesIntoTheText() {
        val text = ComposerText.of("abc", selectionStart = 99, selectionEnd = -5)

        assertEquals(3, text.selectionStart)
        assertEquals(0, text.selectionEnd)
        assertEquals(0, text.selectionMin)
        assertEquals(3, text.selectionMax)
    }

    @Test
    fun reversedSelectionKeepsWhichEdgeIsTheCaret() {
        val text = ComposerText.of("abc", selectionStart = 2, selectionEnd = 1)

        assertFalse(text.isCollapsed)
        assertEquals(1, text.selectionMin)
        assertEquals(2, text.selectionMax)
        assertEquals(1, text.cursor)
    }

    @Test
    fun selectAndMoveCursorClamp() {
        val text = ComposerText.of("abc")

        assertEquals(ComposerText.of("abc", 9, 9), text.moveCursorTo(9))
        assertEquals(ComposerText.of("abc", 0, 3), text.select(-1, 9))
    }

    @Test
    fun replaceSelectionReplacesTheSelectedRangeAndMovesCaretAfterTheInsert() {
        val text = ComposerText.of("abc", selectionStart = 1, selectionEnd = 2)

        val replaced = text.replaceSelection("XY")

        assertEquals("aXYc", replaced.text)
        assertEquals(3, replaced.cursor)
        assertTrue(replaced.isCollapsed)
    }

    @Test
    fun replaceSelectionWithAReversedSelectionUsesTheMinToMaxRange() {
        val text = ComposerText.of("abcd", selectionStart = 2, selectionEnd = 1)

        val replaced = text.replaceSelection("X")

        assertEquals("aXcd", replaced.text)
        assertEquals(2, replaced.cursor)
    }

    @Test
    fun replaceSelectionAtTheCaretInsertsWithoutDroppingText() {
        val text = ComposerText.of("hi")

        val appended = text.replaceSelection("!")
        val prepended = text.moveCursorTo(0).replaceSelection(">")

        assertEquals("hi!", appended.text)
        assertEquals(3, appended.cursor)
        assertEquals(">hi", prepended.text)
        assertEquals(1, prepended.cursor)
    }

    @Test
    fun withTextReplacesTheValueAndCollapsesTheCaretAtTheEnd() {
        val text = ComposerText.of("abc", selectionStart = 1, selectionEnd = 2)

        val edited = text.withText("abcd")

        assertEquals("abcd", edited.text)
        assertEquals(4, edited.cursor)
        assertTrue(edited.isCollapsed)
    }

    @Test
    fun equalityComparesTextAndBothSelectionEdges() {
        assertEquals(ComposerText.of("abc", 1, 2), ComposerText.of("abc", 1, 2))
        assertEquals(
            ComposerText.of("abc", 1, 2).hashCode(),
            ComposerText.of("abc", 1, 2).hashCode(),
        )
        assertNotEquals(ComposerText.of("abc", 1, 2), ComposerText.of("abc", 2, 1))
        assertNotEquals(ComposerText.of("abc", 1, 2), ComposerText.of("abd", 1, 2))
    }
}
