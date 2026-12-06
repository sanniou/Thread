package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.v2.inboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The inbox cursor is state, so Enter/O can be asserted without the sheet. */
class InboxRovingFocusV2Test {

    private val loaded = InboxStateV2(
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
        phase = InboxLoadPhaseV2.Ready,
        counts = InboxFilterCounts(all = 3, unread = 2),
        totalCount = 3,
    )

    private fun reduce(state: InboxStateV2, event: InboxEventV2): InboxStateV2 =
        InboxReducerV2.reduce(state, event).state

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(loaded, InboxEventV2.FocusNext)
        assertEquals("m1", state.focusedId)
        state = reduce(state, InboxEventV2.FocusNext)
        assertEquals("r1", state.focusedId)
        state = reduce(state, InboxEventV2.FocusPrevious)
        assertEquals("m1", state.focusedId)
    }

    @Test
    fun edgesSelectLoadedRows() {
        assertEquals("m1", reduce(loaded, InboxEventV2.FocusFirst).focusedId)
        assertEquals("s1", reduce(loaded, InboxEventV2.FocusLast).focusedId)
    }

    @Test
    fun enterOpensTheDetailAndMarksUnreadRowsRead() {
        val state = reduce(loaded.copy(focusedId = "m1"), InboxEventV2.OpenFocused)
        assertEquals("m1", state.detailId)
        assertEquals(true, state.item("m1")?.read)
    }

    @Test
    fun oOpensTheContentInTheReadingPane() {
        val focusedUnread = loaded.copy(focusedId = "m1")
        // A routable row gets OpenItem straight from the cursor, without opening
        // the detail sheet first.
        val reduction = InboxReducerV2.reduce(focusedUnread, InboxEventV2.OpenFocusedInPane)
        assertEquals("m1", (reduction.effects.single() as InboxEffectV2.OpenItem).item.id)
        assertEquals("m1", reduction.state.focusedId)
    }

    @Test
    fun aNonRoutableRowFallsBackToItsDetailSheet() {
        val reduction = InboxReducerV2.reduce(
            loaded.copy(focusedId = "r1"),
            InboxEventV2.OpenFocusedInPane,
        )
        assertEquals("r1", reduction.state.detailId)
        assertNull(reduction.effects.filterIsInstance<InboxEffectV2.OpenItem>().firstOrNull())
    }
}
