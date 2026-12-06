package ai.saniou.thread.v2.library

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.V2LibraryFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** J/K, Home/End and Enter/O read and write `focusedId` in the Library reducer. */
class LibraryRovingFocusV2Test {

    private val loaded = LibraryStateV2(
        items = listOf(
            V2LibraryFixtures.quote("q1", "帖子一"),
            V2LibraryFixtures.quote("q2", "帖子二"),
            V2LibraryFixtures.text("t1", "笔记一"),
        ),
        phase = LibraryLoadPhaseV2.Ready,
        totalCount = 3,
    )

    private fun reduce(state: LibraryStateV2, event: LibraryEventV2): LibraryStateV2 =
        LibraryReducerV2.reduce(state, event).state

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(loaded, LibraryEventV2.FocusNext)
        assertEquals("q1", state.focusedId)
        state = reduce(state, LibraryEventV2.FocusNext)
        assertEquals("q2", state.focusedId)
        state = reduce(state, LibraryEventV2.FocusPrevious)
        assertEquals("q1", state.focusedId)
        state = reduce(state, LibraryEventV2.FocusPrevious)
        assertEquals("q1", state.focusedId)
    }

    @Test
    fun edgesSelectTheLoadedFirstAndLast() {
        assertEquals("q1", reduce(loaded, LibraryEventV2.FocusFirst).focusedId)
        assertEquals("t1", reduce(loaded, LibraryEventV2.FocusLast).focusedId)
    }

    @Test
    fun middleClickOpensTheRowInTheReadingPaneWithoutTheSheet() {
        val reduction = LibraryReducerV2.reduce(loaded, LibraryEventV2.OpenInPane("q1"))
        assertEquals("q1", reduction.state.focusedId)
        assertNull(reduction.state.detailId)
        assertEquals("q1", (reduction.effects.single() as LibraryEffectV2.OpenItem).item.id)
    }

    @Test
    fun enterOpensTheDetailSheetForTheFocusedRow() {
        val state = reduce(loaded.copy(focusedId = "q2"), LibraryEventV2.OpenFocused)
        assertEquals("q2", state.detailId)
        assertEquals("q2", state.selectedId)
    }

    @Test
    fun oOpensTheFocusedRowInTheReadingPane() {
        val reduction = LibraryReducerV2.reduce(
            loaded.copy(focusedId = "q2"),
            LibraryEventV2.OpenFocusedInPane,
        )
        assertEquals("q2", (reduction.effects.single() as LibraryEffectV2.OpenItem).item.id)
        assertNull(reduction.state.detailId)
    }

    @Test
    fun aPageThatDropsTheRowKeepsTheNearestSurvivor() {
        val state = reduce(
            loaded.copy(focusedId = "q2"),
            LibraryEventV2.Loaded(
                items = listOf(
                    V2LibraryFixtures.quote("q1", "帖子一"),
                    V2LibraryFixtures.text("t1", "笔记一"),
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
