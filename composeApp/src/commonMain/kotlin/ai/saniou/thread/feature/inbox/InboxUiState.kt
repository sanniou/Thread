package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxSummary
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable UI state of the Inbox screen.
 *
 * The paging flow is part of the state so the screen renders from one object; transitions are
 * produced only by [InboxReducer].
 */
data class InboxUiState(
    val summary: InboxSummary = InboxSummary(),
    val filter: InboxFilter = InboxFilter(),
    val message: String? = null,
    val inboxPagingData: Flow<PagingData<InboxEvent>> = emptyFlow(),
)
