package ai.saniou.thread.v2.feed

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The roving cursor is reducer state, so J/K/Enter/O are asserted without a
 * window. `focusedId` is the only "current row" in the feed: it survives a
 * refresh and is what Enter opens.
 */
class FeedRovingFocusV2Test {

    private fun item(id: String) = FeedItemV2(
        id = id,
        sourceId = "tieba",
        sourceName = "贴吧",
        channelName = "吧名",
        title = id,
        excerpt = "",
        timeLabel = "now",
    )

    private val rows = listOf(item("a"), item("b"), item("c"))
    private val loaded = FeedStateV2(items = rows, phase = FeedLoadPhaseV2.Ready)

    private fun reduce(state: FeedStateV2, event: FeedEventV2): FeedStateV2 =
        FeedReducerV2.reduce(state, event).state

    @Test
    fun jAndKMoveTheCursorAndClampAtTheEdges() {
        var state = reduce(loaded, FeedEventV2.FocusNext)
        assertEquals("a", state.focusedId)
        state = reduce(state, FeedEventV2.FocusNext)
        assertEquals("b", state.focusedId)
        state = reduce(state, FeedEventV2.FocusPrevious)
        assertEquals("a", state.focusedId)
        state = reduce(state, FeedEventV2.FocusPrevious)
        assertEquals("a", state.focusedId)
    }

    @Test
    fun homeAndEndJumpToTheLoadedEdges() {
        assertEquals("a", reduce(loaded, FeedEventV2.FocusFirst).focusedId)
        assertEquals("c", reduce(loaded, FeedEventV2.FocusLast).focusedId)
    }

    @Test
    fun enterOpensTheFocusedRowAndKeepsTheCursor() {
        val focused = loaded.copy(focusedId = "b")
        val reduction = FeedReducerV2.reduce(focused, FeedEventV2.OpenFocused)
        assertEquals("b", reduction.state.focusedId)
        val effect = reduction.effects.filterIsInstance<FeedEffectV2.OpenItem>().single()
        assertEquals("b", effect.item.id)
    }

    @Test
    fun enterWithNoCursorOpensTheFirstRow() {
        val reduction = FeedReducerV2.reduce(loaded, FeedEventV2.OpenFocused)
        assertEquals("a", (reduction.effects.single() as FeedEffectV2.OpenItem).item.id)
        assertEquals("a", reduction.state.focusedId)
    }

    @Test
    fun aRefreshKeepsTheCursorOnTheSameRowOrItsNearestSurvivor() {
        val loadedReduction = FeedReducerV2.reduce(
            loaded.copy(focusedId = "b"),
            FeedEventV2.Loaded(items = listOf(item("b"), item("d")), totalItems = 2),
        )
        assertEquals("b", loadedReduction.state.focusedId)

        val dropped = FeedReducerV2.reduce(
            loaded.copy(focusedId = "b"),
            FeedEventV2.Loaded(items = listOf(item("a"), item("c")), totalItems = 2),
        )
        assertEquals("c", dropped.state.focusedId)
    }
}
