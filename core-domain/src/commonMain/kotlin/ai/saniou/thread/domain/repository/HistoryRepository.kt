package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.history.HistoryItem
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
}
