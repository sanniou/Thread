package ai.saniou.coreui.v2.patterns

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The roving cursor is reducer state, so its arithmetic is testable without a
 * window: no cursor starts at the edge, movement clamps instead of wrapping, and
 * a filtered/refreshed list keeps the nearest surviving row.
 */
class ThreadListFocusV2Test {

    private val ids = listOf("a", "b", "c")

    @Test
    fun noCursorStartsAtTheMatchingEdge() {
        assertEquals("a", threadFocusMoveV2(ids, null, 1))
        assertEquals("c", threadFocusMoveV2(ids, null, -1))
    }

    @Test
    fun movementClampsAndNeverWraps() {
        assertEquals("c", threadFocusMoveV2(ids, "c", 1))
        assertEquals("a", threadFocusMoveV2(ids, "a", -1))
        assertEquals("b", threadFocusMoveV2(ids, "a", 1))
        assertEquals("b", threadFocusMoveV2(ids, "c", -1))
    }

    @Test
    fun aStaleCursorFallsBackToTheEdge() {
        assertEquals("a", threadFocusMoveV2(ids, "gone", 1))
        assertEquals("c", threadFocusMoveV2(ids, "gone", -1))
        assertNull(threadFocusMoveV2(emptyList(), "a", 1))
    }

    @Test
    fun reconcileKeepsTheSameIdOrTheNearestSurvivor() {
        assertEquals("b", threadFocusReconcileV2(ids, "b"))
        assertEquals("c", threadFocusReconcileV2(ids, "gone", previousIndex = 2))
        assertEquals("c", threadFocusReconcileV2(ids, "gone", previousIndex = 4))
        assertNull(threadFocusReconcileV2(emptyList(), "a"))
        assertNull(threadFocusReconcileV2(ids, null))
    }

    @Test
    fun edgeHelpersSelectFirstAndLast() {
        assertEquals("a", threadFocusEdgeV2(ids, last = false))
        assertEquals("c", threadFocusEdgeV2(ids, last = true))
        assertNull(threadFocusEdgeV2(emptyList(), last = true))
    }
}
