package ai.saniou.thread.feature.library

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.LibraryFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** J/K, Home/End and Enter/O read and write `focusedId` in the Library reducer. */
class LibraryRovingFocusTest {

    private val loaded = LibraryState(
        items = listOf(
            LibraryFixtures.quote("q1", "帖子一"),
            LibraryFixtures.quote("q2", "帖子二"),
            LibraryFixtures.text("t1", "笔记一"),
        ),
        phase = LibraryLoadPhase.Ready,
        totalCount = 3,
    )

    private fun reduce(state: LibraryState, event: LibraryEvent): LibraryState =
        LibraryReducer.reduce(state, event).state

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(loaded, LibraryEvent.FocusNext)
        assertEquals("q1", state.focusedId)
        state = reduce(state, LibraryEvent.FocusNext)
        assertEquals("q2", state.focusedId)
        state = reduce(state, LibraryEvent.FocusPrevious)
        assertEquals("q1", state.focusedId)
        state = reduce(state, LibraryEvent.FocusPrevious)
        assertEquals("q1", state.focusedId)
    }

    @Test
    fun edgesSelectTheLoadedFirstAndLast() {
        assertEquals("q1", reduce(loaded, LibraryEvent.FocusFirst).focusedId)
        assertEquals("t1", reduce(loaded, LibraryEvent.FocusLast).focusedId)
    }

    @Test
    fun middleClickOpensTheRowInTheReadingPaneWithoutTheSheet() {
        val reduction = LibraryReducer.reduce(loaded, LibraryEvent.OpenInPane("q1"))
        assertEquals("q1", reduction.state.focusedId)
        assertNull(reduction.state.detailId)
        assertEquals("q1", (reduction.effects.single() as LibraryEffect.OpenItem).item.id)
    }

    @Test
    fun enterOpensTheDetailSheetForTheFocusedRow() {
        val state = reduce(loaded.copy(focusedId = "q2"), LibraryEvent.OpenFocused)
        assertEquals("q2", state.detailId)
        assertEquals("q2", state.selectedId)
    }

    @Test
    fun oOpensTheFocusedRowInTheReadingPane() {
        val reduction = LibraryReducer.reduce(
            loaded.copy(focusedId = "q2"),
            LibraryEvent.OpenFocusedInPane,
        )
        assertEquals("q2", (reduction.effects.single() as LibraryEffect.OpenItem).item.id)
        assertNull(reduction.state.detailId)
    }

    @Test
    fun aPageThatDropsTheRowKeepsTheNearestSurvivor() {
        val state = reduce(
            loaded.copy(focusedId = "q2"),
            LibraryEvent.Loaded(
                items = listOf(
                    LibraryFixtures.quote("q1", "帖子一"),
                    LibraryFixtures.text("t1", "笔记一"),
                ),
                nextToken = PageToken("t"),
                hasMore = true,
                totalCount = 2,
            ),
        )
        assertEquals("t1", state.focusedId)
        assertTrue(state.items.none { it.id == "q2" })
    }
}
