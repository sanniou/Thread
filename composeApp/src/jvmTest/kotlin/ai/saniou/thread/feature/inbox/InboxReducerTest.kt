package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSummary
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class InboxReducerTest {

    @Test
    fun queryChangeIsTruncatedInsideTheFilter() {
        val next = InboxReducer.reduce(
            InboxUiState(filter = InboxFilter(unreadOnly = true)),
            InboxAction.QueryChanged("q".repeat(200)),
        )

        assertEquals(160, next.filter.query.length)
        assertTrue(next.filter.unreadOnly)
    }

    @Test
    fun eachFilterToggleOnlyTouchesItsOwnField() {
        val base = InboxUiState()
        val unread = InboxReducer.reduce(base, InboxAction.UnreadOnlyChanged(true))
        assertEquals(InboxFilter(unreadOnly = true), unread.filter)

        val muted = InboxReducer.reduce(unread, InboxAction.IncludeMutedChanged(true))
        assertEquals(InboxFilter(unreadOnly = true, includeMuted = true), muted.filter)

        val source = InboxReducer.reduce(muted, InboxAction.SourceChanged("source-a"))
        assertEquals("source-a", source.filter.sourceId)

        val kind = InboxReducer.reduce(source, InboxAction.KindChanged(InboxKind.REPLY))
        assertEquals(InboxKind.REPLY, kind.filter.kind)

        assertNull(
            InboxReducer.reduce(kind, InboxAction.KindChanged(null)).filter.kind,
        )
    }

    @Test
    fun summaryAndPagingReplacementAreApplied() {
        val paging = flowOf(PagingData.empty<InboxEvent>())
        val summary = InboxSummary(total = 3, unread = 1)

        val withSummary = InboxReducer.reduce(
            InboxUiState(),
            InboxAction.SummaryLoaded(summary),
        )
        assertEquals(summary, withSummary.summary)

        val withPaging = InboxReducer.reduce(
            withSummary,
            InboxAction.InboxPagingDataReplaced(paging),
        )
        assertSame(paging, withPaging.inboxPagingData)
        assertEquals(summary, withPaging.summary)
    }

    @Test
    fun messagesCanBeSetAndCleared() {
        val withMessage = InboxReducer.reduce(
            InboxUiState(),
            InboxAction.MessageSet("message"),
        )
        assertEquals("message", withMessage.message)

        assertNull(InboxReducer.reduce(withMessage, InboxAction.MessageShown).message)
    }
}
