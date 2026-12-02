package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSummary
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the Inbox screen, including async completions. */
sealed interface InboxAction {
    data class QueryChanged(val value: String) : InboxAction
    data class UnreadOnlyChanged(val value: Boolean) : InboxAction
    data class IncludeMutedChanged(val value: Boolean) : InboxAction
    data class SourceChanged(val sourceId: String?) : InboxAction
    data class KindChanged(val kind: InboxKind?) : InboxAction
    data class SummaryLoaded(val summary: InboxSummary) : InboxAction
    data class InboxPagingDataReplaced(
        val pagingData: Flow<PagingData<InboxEvent>>,
    ) : InboxAction
    data class MessageSet(val message: String) : InboxAction
    data object MessageShown : InboxAction
}

/**
 * Pure, synchronous state transitions for Inbox.
 *
 * No coroutines, repositories or Compose here: given the same state and action the result is
 * always identical, which is what makes the screen cheap to test.
 */
object InboxReducer {

    /** Same bound the screen always applied to its search box. */
    const val MAX_QUERY_LENGTH = 160

    fun reduce(state: InboxUiState, action: InboxAction): InboxUiState = when (action) {
        is InboxAction.QueryChanged -> state.copy(
            filter = state.filter.copy(query = action.value.take(MAX_QUERY_LENGTH)),
        )

        is InboxAction.UnreadOnlyChanged -> state.copy(
            filter = state.filter.copy(unreadOnly = action.value),
        )

        is InboxAction.IncludeMutedChanged -> state.copy(
            filter = state.filter.copy(includeMuted = action.value),
        )

        is InboxAction.SourceChanged -> state.copy(
            filter = state.filter.copy(sourceId = action.sourceId),
        )

        is InboxAction.KindChanged -> state.copy(
            filter = state.filter.copy(kind = action.kind),
        )

        is InboxAction.SummaryLoaded -> state.copy(summary = action.summary)

        is InboxAction.InboxPagingDataReplaced ->
            state.copy(inboxPagingData = action.pagingData)

        is InboxAction.MessageSet -> state.copy(message = action.message)

        InboxAction.MessageShown -> state.copy(message = null)
    }
}
