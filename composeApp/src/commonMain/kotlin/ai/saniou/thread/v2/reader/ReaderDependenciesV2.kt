package ai.saniou.thread.v2.reader

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The narrow port the Reader surface needs. The production adapter maps
 * `ReaderRepository` to it; previews and tests supply fakes.
 *
 * `recentArticles` is the only list read available without Paging. The adapter
 * maps `getRecentArticles(limit, offset)` one-to-one, so the source/filter
 * selection in [ReaderStateV2] operates on the bounded window already loaded.
 * `hasMore` is derived from a full page, never invented.
 */
interface ReaderDependenciesV2 {
    fun observeSources(): Flow<List<ReaderSourceV2>>

    suspend fun recentArticles(limit: Int, offset: Int): Result<ReaderArticlePageV2>

    suspend fun refreshAll(): Result<ReaderRefreshReportV2>

    suspend fun refreshSource(sourceId: String): Result<Unit>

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

    fun copyArticleLink(link: String)

    fun shareArticle(title: String, link: String)

    fun copyText(text: String)

    /**
     * Honest no-op port used by shell tests that never open the Reader route.
     * Every read fails loudly instead of fabricating a feed list.
     */
    companion object {
        val Empty: ReaderDependenciesV2 = object : ReaderDependenciesV2 {
            override fun observeSources(): Flow<List<ReaderSourceV2>> = emptyFlow()

            override suspend fun recentArticles(
                limit: Int,
                offset: Int,
            ): Result<ReaderArticlePageV2> =
                Result.failure(UnsupportedOperationException("订阅读取尚未接入"))

            override suspend fun refreshAll(): Result<ReaderRefreshReportV2> =
                Result.failure(UnsupportedOperationException("订阅刷新尚未接入"))

            override suspend fun refreshSource(sourceId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("订阅刷新尚未接入"))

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

            override fun copyArticleLink(link: String) = Unit

            override fun shareArticle(title: String, link: String) = Unit

            override fun copyText(text: String) = Unit
        }
    }
}
