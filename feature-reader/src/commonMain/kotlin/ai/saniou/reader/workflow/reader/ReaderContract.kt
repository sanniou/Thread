package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat

enum class ArticleFilter {
    ALL, UNREAD, BOOKMARKED
}

data class ReaderTransferDialog(
    val format: ReaderSubscriptionFormat,
    val isImport: Boolean,
    val payload: String = "",
)

/**
 * User intents of the reader screen. All rendering state lives in [ReaderUiState].
 */
interface ReaderContract {
    sealed interface Event {
        data class OnSelectFeedSource(val id: String?) : Event
        object OnShowAddDialog : Event
        data class OnShowEditDialog(val source: FeedSource) : Event
        object OnDismissDialog : Event
        data class OnSaveSource(val source: FeedSource) : Event
        data class OnDeleteSource(val id: String) : Event
        data class OnRefreshFeedSource(val id: String) : Event
        object OnRefreshAll : Event
        data class OnMarkArticleAsRead(val id: String, val isRead: Boolean) : Event
        data class OnSearchQueryChanged(val query: String) : Event
        data class OnFilterChanged(val filter: ArticleFilter) : Event
        data class OnListPositionChanged(val contextKey: String, val index: Int, val offset: Int) : Event
        data class OnExportSubscriptions(val format: ReaderSubscriptionFormat) : Event
        data class OnShowImport(val format: ReaderSubscriptionFormat) : Event
        data class OnImportSubscriptions(val payload: String, val format: ReaderSubscriptionFormat) : Event
        object OnDismissTransfer : Event
        object OnMessageShown : Event
    }
}
