package ai.saniou.thread.v2.reader

import ai.saniou.thread.domain.paging.PageAnchor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/**
 * The narrow port the Reader surface needs. The production adapter maps
 * `ReaderRepository` to it; previews and tests supply fakes.
 *
 * The article list is a real filtered keyset read: [articlePage] receives the
 * exact source/All-Unread-Bookmarked/search query plus an opaque [PageAnchor] and
 * returns the rows, the next token and the total count for that query, so the
 * store can page without ever loading a fixed in-memory window or doing offset
 * arithmetic. A stale token surfaces as `StalePageToken` so the store restarts. [articleCounts] is the same scope's
 * All/Unread/Bookmarked count, which is what the chips show.
 *
 * [observeScheduler] exposes the host's `ReaderRefreshScheduler` state. A null
 * emission means the running shell does not own a scheduler; the sheet then
 * says so instead of showing invented status.
 */
interface ReaderDependenciesV2 {
    fun observeSources(): Flow<List<ReaderSourceV2>>

    fun observeScheduler(): Flow<ReaderSchedulerV2?>

    suspend fun articlePage(
        query: ReaderArticleQueryV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<ReaderArticlePageV2>

    suspend fun articleCounts(query: ReaderArticleQueryV2): Result<ReaderFilterCountsV2>

    suspend fun refreshAll(): Result<ReaderRefreshReportV2>

    suspend fun refreshSource(sourceId: String): Result<Unit>

    /** Runs the scheduler's due set right now and returns its report. */
    suspend fun refreshDueNow(): Result<ReaderRefreshReportV2>

    /** Persists `FeedSource.autoRefresh` / `refreshInterval` through the repository. */
    suspend fun updateSourceRefresh(
        sourceId: String,
        autoRefresh: Boolean,
        refreshIntervalMs: Long,
    ): Result<ReaderSourceV2>

    suspend fun addSource(draft: ReaderSourceDraftV2): Result<ReaderSourceV2>

    suspend fun updateSource(draft: ReaderSourceDraftV2): Result<ReaderSourceV2>

    suspend fun deleteSource(sourceId: String): Result<Unit>

    suspend fun exportSubscriptions(format: ReaderTransferFormatV2): Result<String>

    suspend fun importSubscriptions(
        payload: String,
        format: ReaderTransferFormatV2,
    ): Result<ReaderImportSummaryV2>

    /** Navigation belongs to the shell, so the port only names the article. */
    fun openArticle(articleId: String)

    /** Clipboard write for an article link; failure is reported, not swallowed. */
    fun copyArticleLink(link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /** Platform share surface; a failure is reported to the page. */
    fun shareArticle(title: String, link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))

    /** Clipboard write for an exported payload; failure is reported, not swallowed. */
    fun copyText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /**
     * Honest no-op port used by shell tests that never open the Reader route.
     * Every read fails loudly instead of fabricating a feed list.
     */
    companion object {
        val Empty: ReaderDependenciesV2 = object : ReaderDependenciesV2 {
            override fun observeSources(): Flow<List<ReaderSourceV2>> = emptyFlow()

            override fun observeScheduler(): Flow<ReaderSchedulerV2?> = flowOf(null)

            override suspend fun articlePage(
                query: ReaderArticleQueryV2,
                anchor: PageAnchor,
                limit: Int,
            ): Result<ReaderArticlePageV2> =
                Result.failure(UnsupportedOperationException("订阅读取尚未接入"))

            override suspend fun articleCounts(
                query: ReaderArticleQueryV2,
            ): Result<ReaderFilterCountsV2> =
                Result.failure(UnsupportedOperationException("订阅读取尚未接入"))

            override suspend fun refreshAll(): Result<ReaderRefreshReportV2> =
                Result.failure(UnsupportedOperationException("订阅刷新尚未接入"))

            override suspend fun refreshSource(sourceId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("订阅刷新尚未接入"))

            override suspend fun refreshDueNow(): Result<ReaderRefreshReportV2> =
                Result.failure(UnsupportedOperationException("定时刷新尚未接入"))

            override suspend fun updateSourceRefresh(
                sourceId: String,
                autoRefresh: Boolean,
                refreshIntervalMs: Long,
            ): Result<ReaderSourceV2> =
                Result.failure(UnsupportedOperationException("订阅写入尚未接入"))

            override suspend fun addSource(
                draft: ReaderSourceDraftV2,
            ): Result<ReaderSourceV2> =
                Result.failure(UnsupportedOperationException("订阅写入尚未接入"))

            override suspend fun updateSource(
                draft: ReaderSourceDraftV2,
            ): Result<ReaderSourceV2> =
                Result.failure(UnsupportedOperationException("订阅写入尚未接入"))

            override suspend fun deleteSource(sourceId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("订阅删除尚未接入"))

            override suspend fun exportSubscriptions(
                format: ReaderTransferFormatV2,
            ): Result<String> =
                Result.failure(UnsupportedOperationException("订阅导出尚未接入"))

            override suspend fun importSubscriptions(
                payload: String,
                format: ReaderTransferFormatV2,
            ): Result<ReaderImportSummaryV2> =
                Result.failure(UnsupportedOperationException("订阅导入尚未接入"))

            override fun openArticle(articleId: String) = Unit

            override fun copyArticleLink(link: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("剪贴板尚未接入"))

            override fun shareArticle(title: String, link: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("分享尚未接入"))

            override fun copyText(text: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("剪贴板尚未接入"))
        }
    }
}
