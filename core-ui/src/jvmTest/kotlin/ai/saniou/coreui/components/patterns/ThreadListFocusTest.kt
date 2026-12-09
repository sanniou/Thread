package ai.saniou.coreui.components.patterns

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The roving cursor is reducer state, so its arithmetic is testable without a
 * window: no cursor starts at the edge, movement clamps instead of wrapping, and
 * a filtered/refreshed list keeps the nearest surviving row.
 */
class ThreadListFocusTest {

    private val ids = listOf("a", "b", "c")

    @Test
    fun noCursorStartsAtTheMatchingEdge() {
        assertEquals("a", threadFocusMove(ids, null, 1))
        assertEquals("c", threadFocusMove(ids, null, -1))
    }

    @Test
    fun movementClampsAndNeverWraps() {
        assertEquals("c", threadFocusMove(ids, "c", 1))
        assertEquals("a", threadFocusMove(ids, "a", -1))
        assertEquals("b", threadFocusMove(ids, "a", 1))
        assertEquals("b", threadFocusMove(ids, "c", -1))
    }

    @Test
    fun aStaleCursorFallsBackToTheEdge() {
        assertEquals("a", threadFocusMove(ids, "gone", 1))
        assertEquals("c", threadFocusMove(ids, "gone", -1))
        assertNull(threadFocusMove(emptyList(), "a", 1))
    }

    @Test
    fun reconcileKeepsTheSameIdOrTheNearestSurvivor() {
        assertEquals("b", threadFocusReconcile(ids, "b"))
        assertEquals("c", threadFocusReconcile(ids, "gone", previousIndex = 2))
        assertEquals("c", threadFocusReconcile(ids, "gone", previousIndex = 4))
        assertNull(threadFocusReconcile(emptyList(), "a"))
        assertNull(threadFocusReconcile(ids, null))
    }

    @Test
    fun edgeHelpersSelectFirstAndLast() {
        assertEquals("a", threadFocusEdge(ids, last = false))
        assertEquals("c", threadFocusEdge(ids, last = true))
        assertNull(threadFocusEdge(emptyList(), last = true))
    }
}
