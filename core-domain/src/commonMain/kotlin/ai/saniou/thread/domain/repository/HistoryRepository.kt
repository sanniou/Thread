package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

interface HistoryRepository {
    fun getHistory(typeFilter: String? = null): Flow<PagingData<HistoryItem>>

    /**
     * Bounded recent-history read for surfaces that do not page (Home
     * continue-reading). Newest `accessTime` first, at most [limit] rows.
     */
    fun observeRecent(limit: Int = 12): Flow<List<HistoryItem>>
    suspend fun addToHistory(item: HistoryItem)
    suspend fun clearHistory()

    /**
     * One keyset page of the persisted history, ordered `accessTime DESC, id ASC`.
     *
     * [request] carries an opaque token: `PageAnchor.Start` for the first page, and
     * the previous response's `next` token to append. The token is bound to
     * [typeFilter] (the query fingerprint), so a token minted for one filter is
     * rejected as stale instead of being reused for another.
     *
     * The default implementation fails honestly: a repository that only supports the
     * legacy `PagingData` read must not pretend to serve a token page. Surfaces then
     * show the failure instead of an empty list that looks like "no history".
     */
    suspend fun getHistoryPage(
        typeFilter: String? = null,
        request: PageRequest,
    ): Result<Page<HistoryItem>> = Result.failure(
        UnsupportedOperationException("该 HistoryRepository 实现未提供 keyset 分页读取"),
    )

    /**
     * Deletes exactly one persisted history row by its row id
     * ([HistoryItem.historyId]). Returns failure for an implementation that does not
     * support removal, and for a row id that is not a real stored row.
     */
    suspend fun removeFromHistory(historyId: Long): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryRepository 实现未提供历史删除"),
    )

    /**
     * Moves the stored resume position of one history row.
     *
     * The reader writes this as the user scrolls; [position] is a floor number,
     * and the two flags are the reader's own PO/倒序 state at that moment. A row
     * that does not exist is ignored: history is written by a visit, and a
     * position without a visit must not create one.
     */
    suspend fun updateHistoryPosition(
        sourceId: String,
        topicId: String,
        position: Long?,
        poOnly: Boolean,
        reverse: Boolean,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryRepository 实现未提供阅读位置写入"),
    )

    /**
     * Records one reply this app posted (我的回复). Local only: Tieba/NMB expose
     * no server "my replies" tab, and a reply posted elsewhere never appears.
     */
    suspend fun recordMyReply(reply: HistoryReply): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryRepository 实现未提供我的回复写入"),
    )

    /** One keyset page of 我的回复, newest first (`createdAt DESC, id ASC`). */
    suspend fun getMyRepliesPage(request: PageRequest): Result<Page<HistoryItem>> = Result.failure(
        UnsupportedOperationException("该 HistoryRepository 实现未提供我的回复分页"),
    )

    /** Deletes one 我的回复 record by its id. */
    suspend fun removeMyReply(replyId: String): Result<Unit> = Result.failure(
        UnsupportedOperationException("该 HistoryRepository 实现未提供我的回复删除"),
    )
}
