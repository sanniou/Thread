package ai.saniou.thread.feature.feed

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The roving cursor is reducer state, so J/K/Enter/O are asserted without a
 * window. `focusedId` is the only "current row" in the feed: it survives a
 * refresh and is what Enter opens.
 */
class FeedRovingFocusTest {

    private fun item(id: String) = FeedItem(
        id = id,
        sourceId = "tieba",
        sourceName = "贴吧",
        channelName = "吧名",
        title = id,
        excerpt = "",
        timeLabel = "now",
    )

    private val rows = listOf(item("a"), item("b"), item("c"))
    private val loaded = FeedState(items = rows, phase = FeedLoadPhase.Ready)

    private fun reduce(state: FeedState, event: FeedEvent): FeedState =
        FeedReducer.reduce(state, event).state

    @Test
    fun jAndKMoveTheCursorAndClampAtTheEdges() {
        var state = reduce(loaded, FeedEvent.FocusNext)
        assertEquals("a", state.focusedId)
        state = reduce(state, FeedEvent.FocusNext)
        assertEquals("b", state.focusedId)
        state = reduce(state, FeedEvent.FocusPrevious)
        assertEquals("a", state.focusedId)
        state = reduce(state, FeedEvent.FocusPrevious)
        assertEquals("a", state.focusedId)
    }

    @Test
    fun homeAndEndJumpToTheLoadedEdges() {
        assertEquals("a", reduce(loaded, FeedEvent.FocusFirst).focusedId)
        assertEquals("c", reduce(loaded, FeedEvent.FocusLast).focusedId)
    }

    @Test
    fun enterOpensTheFocusedRowAndKeepsTheCursor() {
        val focused = loaded.copy(focusedId = "b")
        val reduction = FeedReducer.reduce(focused, FeedEvent.OpenFocused)
        assertEquals("b", reduction.state.focusedId)
        val effect = reduction.effects.filterIsInstance<FeedEffect.OpenItem>().single()
        assertEquals("b", effect.item.id)
    }

    @Test
    fun enterWithNoCursorOpensTheFirstRow() {
        val reduction = FeedReducer.reduce(loaded, FeedEvent.OpenFocused)
        assertEquals("a", (reduction.effects.single() as FeedEffect.OpenItem).item.id)
        assertEquals("a", reduction.state.focusedId)
    }

    @Test
    fun aRefreshKeepsTheCursorOnTheSameRowOrItsNearestSurvivor() {
        val loadedReduction = FeedReducer.reduce(
            loaded.copy(focusedId = "b"),
            FeedEvent.Loaded(items = listOf(item("b"), item("d")), totalItems = 2),
        )
        assertEquals("b", loadedReduction.state.focusedId)

        val dropped = FeedReducer.reduce(
            loaded.copy(focusedId = "b"),
            FeedEvent.Loaded(items = listOf(item("a"), item("c")), totalItems = 2),
        )
        assertEquals("c", dropped.state.focusedId)
    }
}
