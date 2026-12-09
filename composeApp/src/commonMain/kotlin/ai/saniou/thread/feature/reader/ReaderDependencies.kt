package ai.saniou.thread.feature.reader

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
interface ReaderDependencies {
    fun observeSources(): Flow<List<ReaderSource>>

    fun observeScheduler(): Flow<ReaderScheduler?>

    suspend fun articlePage(
        query: ReaderArticleQuery,
        anchor: PageAnchor,
        limit: Int,
    ): Result<ReaderArticlePage>

    suspend fun articleCounts(query: ReaderArticleQuery): Result<ReaderFilterCounts>

    suspend fun refreshAll(): Result<ReaderRefreshReport>

    suspend fun refreshSource(sourceId: String): Result<Unit>

    /** Runs the scheduler's due set right now and returns its report. */
    suspend fun refreshDueNow(): Result<ReaderRefreshReport>

    /** Persists `FeedSource.autoRefresh` / `refreshInterval` through the repository. */
    suspend fun updateSourceRefresh(
        sourceId: String,
        autoRefresh: Boolean,
        refreshIntervalMs: Long,
    ): Result<ReaderSource>

    suspend fun addSource(draft: ReaderSourceDraft): Result<ReaderSource>

    suspend fun updateSource(draft: ReaderSourceDraft): Result<ReaderSource>

    suspend fun deleteSource(sourceId: String): Result<Unit>

    suspend fun exportSubscriptions(format: ReaderTransferFormat): Result<String>

    suspend fun importSubscriptions(
        payload: String,
        format: ReaderTransferFormat,
    ): Result<ReaderImportSummary>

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
        val Empty: ReaderDependencies = object : ReaderDependencies {
            override fun observeSources(): Flow<List<ReaderSource>> = emptyFlow()

            override fun observeScheduler(): Flow<ReaderScheduler?> = flowOf(null)

            override suspend fun articlePage(
                query: ReaderArticleQuery,
                anchor: PageAnchor,
                limit: Int,
            ): Result<ReaderArticlePage> =
                Result.failure(UnsupportedOperationException("订阅读取尚未接入"))

            override suspend fun articleCounts(
                query: ReaderArticleQuery,
            ): Result<ReaderFilterCounts> =
                Result.failure(UnsupportedOperationException("订阅读取尚未接入"))

            override suspend fun refreshAll(): Result<ReaderRefreshReport> =
                Result.failure(UnsupportedOperationException("订阅刷新尚未接入"))

            override suspend fun refreshSource(sourceId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("订阅刷新尚未接入"))

            override suspend fun refreshDueNow(): Result<ReaderRefreshReport> =
                Result.failure(UnsupportedOperationException("定时刷新尚未接入"))

            override suspend fun updateSourceRefresh(
                sourceId: String,
                autoRefresh: Boolean,
                refreshIntervalMs: Long,
            ): Result<ReaderSource> =
                Result.failure(UnsupportedOperationException("订阅写入尚未接入"))

            override suspend fun addSource(
                draft: ReaderSourceDraft,
            ): Result<ReaderSource> =
                Result.failure(UnsupportedOperationException("订阅写入尚未接入"))

            override suspend fun updateSource(
                draft: ReaderSourceDraft,
            ): Result<ReaderSource> =
                Result.failure(UnsupportedOperationException("订阅写入尚未接入"))

            override suspend fun deleteSource(sourceId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("订阅删除尚未接入"))

            override suspend fun exportSubscriptions(
                format: ReaderTransferFormat,
            ): Result<String> =
                Result.failure(UnsupportedOperationException("订阅导出尚未接入"))

            override suspend fun importSubscriptions(
                payload: String,
                format: ReaderTransferFormat,
            ): Result<ReaderImportSummary> =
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
