@file:OptIn(ExperimentalUuidApi::class)

package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.reader.ReaderArticlePageV2
import ai.saniou.thread.v2.reader.ReaderArticleQueryV2
import ai.saniou.thread.v2.reader.ReaderArticleV2
import ai.saniou.thread.v2.reader.ReaderDependenciesV2
import ai.saniou.thread.v2.reader.ReaderFeedTypeV2
import ai.saniou.thread.v2.reader.ReaderFilterCountsV2
import ai.saniou.thread.v2.reader.ReaderFilterV2
import ai.saniou.thread.v2.reader.ReaderImportSummaryV2
import ai.saniou.thread.v2.reader.ReaderRefreshReportV2
import ai.saniou.thread.v2.reader.ReaderSchedulerV2
import ai.saniou.thread.v2.reader.ReaderSourceDraftV2
import ai.saniou.thread.v2.reader.ReaderSourceV2
import ai.saniou.thread.v2.reader.ReaderTransferFormatV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Production [ReaderDependenciesV2] over [ReaderRepository].
 *
 * Mapping notes:
 * - `observeSources` joins the source flow with each source's total/unread
 *   count flow, so the source column and phone chips show repository counts
 *   instead of counting a loaded window.
 * - `articlePage` maps the presentation query to the repository's own SQL
 *   filters (source, read flag, bookmark flag, title/content search) and asks
 *   for one keyset page (anchored on the previous page's token) plus the
 *   matching total. This is database-filtered paging over the local article
 *   cache; RSS/JSON/HTML feeds are fetched by refresh jobs, so there is no
 *   per-request server-side article query.
 * - `articleCounts` uses the same three SQL count queries as the paging filter.
 * - `observeScheduler` maps the host-owned `ReaderRefreshScheduler` state; it
 *   emits null when the adapter was built without one.
 * - Add/edit keeps repository invariants: a new id is generated for adds, and
 *   an edit preserves `lastUpdate`, icon, auto-refresh and interval because the
 *   v2 form does not edit them. The scheduler sheet edits those two fields
 *   through [updateSourceRefresh].
 * - OPML and JSON are both implemented by `ReaderSubscriptionCodec`; this
 *   adapter only maps the presentation enum.
 */
class DomainReaderDependenciesV2(
    private val readerRepository: ReaderRepository,
    private val scheduler: ReaderRefreshScheduler? = null,
    private val onOpenArticle: (String) -> Unit = {},
    private val onShare: ((title: String, link: String) -> Unit)? = null,
    private val onCopy: ((String) -> Unit)? = null,
    private val newSourceId: () -> String = { Uuid.random().toString() },
    private val nowMs: () -> Long = { currentTimeMs() },
) : ReaderDependenciesV2 {

    override fun observeSources(): Flow<List<ReaderSourceV2>> =
        readerRepository.getAllFeedSources().flatMapLatest { sources ->
            if (sources.isEmpty()) {
                flowOf(emptyList())
            } else {
                val counts = sources.map { source ->
                    readerRepository.getArticleCounts(source.id)
                }
                combine(counts) { perSource ->
                    val now = nowMs()
                    sources.mapIndexed { index, source ->
                        source.toReaderSourceV2(
                            nowMs = now,
                            articleCount = perSource[index].first,
                            unreadCount = perSource[index].second,
                        )
                    }
                }
            }
        }

    override fun observeScheduler(): Flow<ReaderSchedulerV2?> {
        val scheduler = scheduler ?: return flowOf(null)
        return scheduler.state.map { state ->
            ReaderSchedulerV2(
                isRunning = state.isRunning,
                dueCount = state.dueCount,
                refreshingSourceIds = state.refreshingSourceIds,
                lastRunEpochMillis = state.lastRunEpochMillis,
                lastRunLabel = state.lastRunEpochMillis?.let { epoch ->
                    relativeTimeLabelV2(nowMs(), epoch)
                },
                lastFailures = state.lastFailures,
            )
        }
    }

    override suspend fun articlePage(
        query: ReaderArticleQueryV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<ReaderArticlePageV2> = runCatching {
        require(limit > 0) { "limit must be positive" }
        val flags = query.flags()
        val page = readerRepository.getArticlesPage(
            feedSourceId = query.sourceId,
            query = query.search,
            isRead = flags.isRead,
            isBookmarked = flags.isBookmarked,
            request = PageRequest(
                anchor = anchor,
                limit = limit,
                queryFingerprint = LocalPagingQueries.reader(
                    feedSourceId = query.sourceId,
                    query = query.search,
                    isRead = flags.isRead,
                    isBookmarked = flags.isBookmarked,
                ),
            ),
        ).getOrThrow()
        val now = nowMs()
        ReaderArticlePageV2(
            items = page.items.map { it.toReaderArticleV2(now) },
            // The count query runs after the rows; a delete in between must not make
            // the page claim fewer rows than it actually carries.
            totalCount = (page.totalItems ?: page.items.size.toLong())
                .coerceAtLeast(page.items.size.toLong())
                .toInt(),
            nextToken = page.next,
            hasMore = page.hasMore,
        )
    }

    override suspend fun articleCounts(
        query: ReaderArticleQueryV2,
    ): Result<ReaderFilterCountsV2> = runCatching {
        val counts = readerRepository.getArticleFilterCounts(
            feedSourceId = query.sourceId,
            query = query.search,
        )
        ReaderFilterCountsV2(
            all = counts.all,
            unread = counts.unread,
            bookmarked = counts.bookmarked,
        )
    }

    override suspend fun refreshAll(): Result<ReaderRefreshReportV2> = runCatching {
        val report = readerRepository.refreshAllFeeds()
        ReaderRefreshReportV2(
            refreshedSourceIds = report.refreshedSourceIds,
            failures = report.failures,
        )
    }

    override suspend fun refreshSource(sourceId: String): Result<Unit> = runCatching {
        readerRepository.refreshFeed(sourceId).getOrThrow()
    }

    override suspend fun refreshDueNow(): Result<ReaderRefreshReportV2> = runCatching {
        val scheduler = scheduler
            ?: error("当前外壳未接入定时刷新调度")
        val report = scheduler.refreshDueNow()
        ReaderRefreshReportV2(
            refreshedSourceIds = report.refreshedSourceIds,
            failures = report.failures,
        )
    }

    override suspend fun updateSourceRefresh(
        sourceId: String,
        autoRefresh: Boolean,
        refreshIntervalMs: Long,
    ): Result<ReaderSourceV2> = runCatching {
        require(refreshIntervalMs >= 60_000L) { "刷新间隔至少为 1 分钟" }
        val existing = readerRepository.getFeedSource(sourceId)
            ?: error("订阅源不存在：$sourceId")
        val updated = existing.copy(
            autoRefresh = autoRefresh,
            refreshInterval = refreshIntervalMs,
        )
        readerRepository.updateFeedSource(updated)
        updated.toReaderSourceV2(nowMs())
    }

    override suspend fun addSource(
        draft: ReaderSourceDraftV2,
    ): Result<ReaderSourceV2> = runCatching {
        val source = FeedSource(
            id = newSourceId(),
            name = draft.name.trim(),
            url = draft.url.trim(),
            type = draft.type.toDomain(),
            description = draft.description.trim().takeIf { it.isNotBlank() },
            iconUrl = null,
            lastUpdate = 0,
            selectorConfig = draft.selectorConfig,
            isRefreshing = false,
            autoRefresh = true,
            refreshInterval = DefaultRefreshIntervalMs,
        )
        readerRepository.addFeedSource(source)
        source.toReaderSourceV2(nowMs())
    }

    override suspend fun updateSource(
        draft: ReaderSourceDraftV2,
    ): Result<ReaderSourceV2> = runCatching {
        val sourceId = draft.sourceId
            ?: error("编辑订阅源缺少 id")
        val existing = readerRepository.getFeedSource(sourceId)
            ?: error("订阅源不存在：$sourceId")
        val type = draft.type.toDomain()
        val selectorConfig = when {
            draft.selectorConfig.isNotEmpty() -> draft.selectorConfig
            type == FeedType.RSS -> draft.selectorConfig
            else -> existing.selectorConfig
        }
        val updated = existing.copy(
            name = draft.name.trim(),
            url = draft.url.trim(),
            type = type,
            description = draft.description.trim().takeIf { it.isNotBlank() },
            selectorConfig = selectorConfig,
        )
        readerRepository.updateFeedSource(updated)
        updated.toReaderSourceV2(nowMs())
    }

    override suspend fun deleteSource(sourceId: String): Result<Unit> = runCatching {
        readerRepository.deleteFeedSource(sourceId)
    }

    override suspend fun exportSubscriptions(
        format: ReaderTransferFormatV2,
    ): Result<String> = runCatching {
        readerRepository.exportSubscriptions(format.toDomain()).getOrThrow()
    }

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderTransferFormatV2,
    ): Result<ReaderImportSummaryV2> = runCatching {
        val report = readerRepository.importSubscriptions(
            payload = payload,
            format = format.toDomain(),
        ).getOrThrow()
        ReaderImportSummaryV2(
            added = report.added,
            updated = report.updated,
            skipped = report.skipped,
        )
    }

    override fun openArticle(articleId: String) {
        if (articleId.isNotBlank()) onOpenArticle(articleId)
    }

    override fun copyArticleLink(link: String): Result<Unit> {
        if (link.isBlank()) return Result.failure(IllegalArgumentException("没有可复制的链接"))
        val copy = onCopy
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(link) }
    }

    override fun shareArticle(title: String, link: String): Result<Unit> {
        val share = onShare
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))
        return runCatching { share(title, link) }
    }

    override fun copyText(text: String): Result<Unit> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("没有可复制的内容"))
        val copy = onCopy
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(text) }
    }

    private data class FilterFlags(val isRead: Boolean?, val isBookmarked: Boolean?)

    private fun ReaderArticleQueryV2.flags(): FilterFlags = when (filter) {
        ReaderFilterV2.All -> FilterFlags(isRead = null, isBookmarked = null)
        ReaderFilterV2.Unread -> FilterFlags(isRead = false, isBookmarked = null)
        ReaderFilterV2.Bookmarked -> FilterFlags(isRead = null, isBookmarked = true)
    }

    private companion object {
        const val DefaultRefreshIntervalMs = 3_600_000L
    }
}

internal fun FeedSource.toReaderSourceV2(
    nowMs: Long,
    articleCount: Int = 0,
    unreadCount: Int = 0,
): ReaderSourceV2 = ReaderSourceV2(
    id = id,
    name = name,
    url = url,
    type = type.toReaderFeedTypeV2(),
    description = description?.takeIf { it.isNotBlank() },
    iconUrl = iconUrl?.takeIf { it.isNotBlank() },
    lastUpdateLabel = if (lastUpdate > 0) {
        relativeTimeLabelV2(nowMs, lastUpdate)
    } else {
        "尚未刷新"
    },
    accent = SourceIdentityTableV2.accentFor(id),
    selectorConfig = selectorConfig,
    autoRefresh = autoRefresh,
    refreshIntervalMs = refreshInterval,
    articleCount = articleCount,
    unreadCount = unreadCount,
)

internal fun ai.saniou.thread.domain.model.reader.ArticleWithSource.toReaderArticleV2(
    nowMs: Long,
): ReaderArticleV2 = ReaderArticleV2(
    id = article.id,
    sourceId = article.feedSourceId,
    sourceName = sourceName.ifBlank { article.feedSourceId },
    title = article.title.ifBlank { "无标题文章" },
    excerpt = article.description.replace('\n', ' ').replace('\r', ' ').trim().take(180),
    publishedLabel = relativeTimeLabelV2(
        nowMs,
        article.publishDate.toEpochMilliseconds(),
    ),
    read = article.isRead,
    bookmarked = article.isBookmarked,
    accent = SourceIdentityTableV2.accentFor(article.feedSourceId),
    link = article.link,
)

internal fun ReaderFeedTypeV2.toDomain(): FeedType = when (this) {
    ReaderFeedTypeV2.Rss -> FeedType.RSS
    ReaderFeedTypeV2.Json -> FeedType.JSON
    ReaderFeedTypeV2.Html -> FeedType.HTML
}

internal fun FeedType.toReaderFeedTypeV2(): ReaderFeedTypeV2 = when (this) {
    FeedType.RSS -> ReaderFeedTypeV2.Rss
    FeedType.JSON -> ReaderFeedTypeV2.Json
    FeedType.HTML -> ReaderFeedTypeV2.Html
}

internal fun ReaderTransferFormatV2.toDomain(): ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat =
    when (this) {
        ReaderTransferFormatV2.Json ->
            ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat.JSON

        ReaderTransferFormatV2.Opml ->
            ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat.OPML
    }

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
