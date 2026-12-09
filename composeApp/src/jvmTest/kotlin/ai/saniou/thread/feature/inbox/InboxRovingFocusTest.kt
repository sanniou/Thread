package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.feature.inboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The inbox cursor is state, so Enter/O can be asserted without the sheet. */
class InboxRovingFocusTest {

    private val loaded = InboxState(
        items = listOf(
            inboxItem(
                id = "m1",
                kind = InboxKind.MENTION,
                title = "提到你",
                timeLabel = "now",
                reference = ContentReference(ContentReferenceKind.TOPIC, "1", sourceId = "nmb"),
            ),
            inboxItem(id = "r1", kind = InboxKind.REPLY, title = "回复", timeLabel = "now", read = true),
            inboxItem(id = "s1", kind = InboxKind.SYSTEM, title = "系统", timeLabel = "now"),
        ),
        phase = InboxLoadPhase.Ready,
        counts = InboxFilterCounts(all = 3, unread = 2),
        totalCount = 3,
    )

    private fun reduce(state: InboxState, event: InboxEvent): InboxState =
        InboxReducer.reduce(state, event).state

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(loaded, InboxEvent.FocusNext)
        assertEquals("m1", state.focusedId)
        state = reduce(state, InboxEvent.FocusNext)
        assertEquals("r1", state.focusedId)
        state = reduce(state, InboxEvent.FocusPrevious)
        assertEquals("m1", state.focusedId)
    }

    @Test
    fun edgesSelectLoadedRows() {
        assertEquals("m1", reduce(loaded, InboxEvent.FocusFirst).focusedId)
        assertEquals("s1", reduce(loaded, InboxEvent.FocusLast).focusedId)
    }

    @Test
    fun enterOpensTheDetailAndMarksUnreadRowsRead() {
        val state = reduce(loaded.copy(focusedId = "m1"), InboxEvent.OpenFocused)
        assertEquals("m1", state.detailId)
        assertEquals(true, state.item("m1")?.read)
    }

    @Test
    fun oOpensTheContentInTheReadingPane() {
        val focusedUnread = loaded.copy(focusedId = "m1")
        // A routable row gets OpenItem straight from the cursor, without opening
        // the detail sheet first.
        val reduction = InboxReducer.reduce(focusedUnread, InboxEvent.OpenFocusedInPane)
        assertEquals("m1", (reduction.effects.single() as InboxEffect.OpenItem).item.id)
        assertEquals("m1", reduction.state.focusedId)
    }

    @Test
    fun aNonRoutableRowFallsBackToItsDetailSheet() {
        val reduction = InboxReducer.reduce(
            loaded.copy(focusedId = "r1"),
            InboxEvent.OpenFocusedInPane,
        )
        assertEquals("r1", reduction.state.detailId)
        assertNull(reduction.effects.filterIsInstance<InboxEffect.OpenItem>().firstOrNull())
    }
}
