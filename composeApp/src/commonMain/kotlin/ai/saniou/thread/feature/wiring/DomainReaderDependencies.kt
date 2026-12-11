@file:OptIn(ExperimentalUuidApi::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.reader.ReaderArticlePage
import ai.saniou.thread.feature.reader.ReaderArticleQuery
import ai.saniou.thread.feature.reader.ReaderArticle
import ai.saniou.thread.feature.reader.ReaderDependencies
import ai.saniou.thread.feature.reader.ReaderFeedType
import ai.saniou.thread.feature.reader.ReaderFilterCounts
import ai.saniou.thread.feature.reader.ReaderFilter
import ai.saniou.thread.feature.reader.ReaderImportSummary
import ai.saniou.thread.feature.reader.ReaderRefreshReport
import ai.saniou.thread.feature.reader.ReaderScheduler
import ai.saniou.thread.feature.reader.ReaderSourceDraft
import ai.saniou.thread.feature.reader.ReaderSource
import ai.saniou.thread.feature.reader.ReaderTransferFormat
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
 * Production [ReaderDependencies] over [ReaderRepository].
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
 *   form does not edit them. The scheduler sheet edits those two fields
 *   through [updateSourceRefresh].
 * - OPML and JSON are both implemented by `ReaderSubscriptionCodec`; this
 *   adapter only maps the presentation enum.
 */
class DomainReaderDependencies(
    private val readerRepository: ReaderRepository,
    private val scheduler: ReaderRefreshScheduler? = null,
    private val onOpenArticle: (String) -> Unit = {},
    private val onShare: ((title: String, link: String) -> Unit)? = null,
    private val onCopy: ((String) -> Unit)? = null,
    private val newSourceId: () -> String = { Uuid.random().toString() },
    private val nowMs: () -> Long = { currentTimeMs() },
) : ReaderDependencies {

    override fun observeSources(): Flow<List<ReaderSource>> =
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
                        source.toReaderSource(
                            nowMs = now,
                            articleCount = perSource[index].first,
                            unreadCount = perSource[index].second,
                        )
                    }
                }
            }
        }

    override fun observeScheduler(): Flow<ReaderScheduler?> {
        val scheduler = scheduler ?: return flowOf(null)
        return scheduler.state.map { state ->
            ReaderScheduler(
                isRunning = state.isRunning,
                dueCount = state.dueCount,
                refreshingSourceIds = state.refreshingSourceIds,
                lastRunEpochMillis = state.lastRunEpochMillis,
                lastRunLabel = state.lastRunEpochMillis?.let { epoch ->
                    relativeTimeLabel(nowMs(), epoch)
                },
                lastFailures = state.lastFailures,
            )
        }
    }

    override suspend fun articlePage(
        query: ReaderArticleQuery,
        anchor: PageAnchor,
        limit: Int,
    ): Result<ReaderArticlePage> = runCatching {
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
        ReaderArticlePage(
            items = page.items.map { it.toReaderArticle(now) },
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
        query: ReaderArticleQuery,
    ): Result<ReaderFilterCounts> = runCatching {
        val counts = readerRepository.getArticleFilterCounts(
            feedSourceId = query.sourceId,
            query = query.search,
        )
        ReaderFilterCounts(
            all = counts.all,
            unread = counts.unread,
            bookmarked = counts.bookmarked,
        )
    }

    override suspend fun refreshAll(): Result<ReaderRefreshReport> = runCatching {
        val report = readerRepository.refreshAllFeeds()
        ReaderRefreshReport(
            refreshedSourceIds = report.refreshedSourceIds,
            failures = report.failures,
        )
    }

    override suspend fun refreshSource(sourceId: String): Result<Unit> = runCatching {
        readerRepository.refreshFeed(sourceId).getOrThrow()
    }

    override suspend fun refreshDueNow(): Result<ReaderRefreshReport> = runCatching {
        val scheduler = scheduler
            ?: error("当前外壳未接入定时刷新调度")
        val report = scheduler.refreshDueNow()
        ReaderRefreshReport(
            refreshedSourceIds = report.refreshedSourceIds,
            failures = report.failures,
        )
    }

    override suspend fun updateSourceRefresh(
        sourceId: String,
        autoRefresh: Boolean,
        refreshIntervalMs: Long,
    ): Result<ReaderSource> = runCatching {
        require(refreshIntervalMs >= 60_000L) { "刷新间隔至少为 1 分钟" }
        val existing = readerRepository.getFeedSource(sourceId)
            ?: error("订阅源不存在：$sourceId")
        val updated = existing.copy(
            autoRefresh = autoRefresh,
            refreshInterval = refreshIntervalMs,
        )
        readerRepository.updateFeedSource(updated)
        updated.toReaderSource(nowMs())
    }

    override suspend fun addSource(
        draft: ReaderSourceDraft,
    ): Result<ReaderSource> = runCatching {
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
        source.toReaderSource(nowMs())
    }

    override suspend fun updateSource(
        draft: ReaderSourceDraft,
    ): Result<ReaderSource> = runCatching {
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
        updated.toReaderSource(nowMs())
    }

    override suspend fun deleteSource(sourceId: String): Result<Unit> = runCatching {
        readerRepository.deleteFeedSource(sourceId)
    }

    override suspend fun exportSubscriptions(
        format: ReaderTransferFormat,
    ): Result<String> = runCatching {
        readerRepository.exportSubscriptions(format.toDomain()).getOrThrow()
    }

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderTransferFormat,
    ): Result<ReaderImportSummary> = runCatching {
        val report = readerRepository.importSubscriptions(
            payload = payload,
            format = format.toDomain(),
        ).getOrThrow()
        ReaderImportSummary(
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

    private fun ReaderArticleQuery.flags(): FilterFlags = when (filter) {
        ReaderFilter.All -> FilterFlags(isRead = null, isBookmarked = null)
        ReaderFilter.Unread -> FilterFlags(isRead = false, isBookmarked = null)
        ReaderFilter.Bookmarked -> FilterFlags(isRead = null, isBookmarked = true)
    }

    private companion object {
        const val DefaultRefreshIntervalMs = 3_600_000L
    }
}

internal fun FeedSource.toReaderSource(
    nowMs: Long,
    articleCount: Int = 0,
    unreadCount: Int = 0,
): ReaderSource = ReaderSource(
    id = id,
    name = name,
    url = url,
    type = type.toReaderFeedType(),
    description = description?.takeIf { it.isNotBlank() },
    iconUrl = iconUrl?.takeIf { it.isNotBlank() },
    lastUpdateLabel = if (lastUpdate > 0) {
        relativeTimeLabel(nowMs, lastUpdate)
    } else {
        "尚未刷新"
    },
    accent = SourceIdentityTable.accentFor(id),
    selectorConfig = selectorConfig,
    autoRefresh = autoRefresh,
    refreshIntervalMs = refreshInterval,
    articleCount = articleCount,
    unreadCount = unreadCount,
)

internal fun ai.saniou.thread.domain.model.reader.ArticleWithSource.toReaderArticle(
    nowMs: Long,
): ReaderArticle = ReaderArticle(
    id = article.id,
    sourceId = article.feedSourceId,
    sourceName = sourceName.ifBlank { article.feedSourceId },
    title = article.title.ifBlank { "无标题文章" },
    excerpt = article.description.replace('\n', ' ').replace('\r', ' ').trim().take(180),
    publishedLabel = articlePublishedLabel(nowMs, article.publishDate.toEpochMilliseconds()),
    read = article.isRead,
    bookmarked = article.isBookmarked,
    accent = SourceIdentityTable.accentFor(article.feedSourceId),
    link = article.link,
)

internal fun ReaderFeedType.toDomain(): FeedType = when (this) {
    ReaderFeedType.Rss -> FeedType.RSS
    ReaderFeedType.Json -> FeedType.JSON
    ReaderFeedType.Html -> FeedType.HTML
}

internal fun FeedType.toReaderFeedType(): ReaderFeedType = when (this) {
    FeedType.RSS -> ReaderFeedType.Rss
    FeedType.JSON -> ReaderFeedType.Json
    FeedType.HTML -> ReaderFeedType.Html
}

internal fun ReaderTransferFormat.toDomain(): ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat =
    when (this) {
        ReaderTransferFormat.Json ->
            ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat.JSON

        ReaderTransferFormat.Opml ->
            ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat.OPML
    }

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
