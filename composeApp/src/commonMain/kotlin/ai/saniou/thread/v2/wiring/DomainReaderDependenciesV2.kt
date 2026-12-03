@file:OptIn(ExperimentalUuidApi::class)

package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.reader.ReaderArticlePageV2
import ai.saniou.thread.v2.reader.ReaderArticleV2
import ai.saniou.thread.v2.reader.ReaderDependenciesV2
import ai.saniou.thread.v2.reader.ReaderFeedTypeV2
import ai.saniou.thread.v2.reader.ReaderImportSummaryV2
import ai.saniou.thread.v2.reader.ReaderRefreshReportV2
import ai.saniou.thread.v2.reader.ReaderSourceDraftV2
import ai.saniou.thread.v2.reader.ReaderSourceV2
import ai.saniou.thread.v2.reader.ReaderTransferFormatV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Production [ReaderDependenciesV2] over [ReaderRepository].
 *
 * Mapping notes:
 * - `observeSources` maps the repository flow one-to-one; the page owns the
 *   bounded article window and filters it locally.
 * - `recentArticles` maps `getRecentArticles(limit, offset)` directly. There is
 *   no source/filter-aware non-Paging query on `ReaderRepository`, so source and
 *   All/Unread/Bookmarked filtering happens over the loaded window in the
 *   reducer. `hasMore` is only true when a full page came back.
 * - Add/edit keeps repository invariants: a new id is generated for adds, and
 *   an edit preserves `lastUpdate`, icon, auto-refresh and interval because the
 *   v2 form does not edit them.
 * - `addSource` writes the draft's selector map unchanged; the add form now
 *   collects JSON/HTML selector rows, so a new non-RSS source carries its real
 *   configuration. `updateSource` only falls back to the stored map when the
 *   submitted draft has no selectors and the type is not RSS.
 * - OPML and JSON are both implemented by `ReaderSubscriptionCodec`; this
 *   adapter only maps the presentation enum.
 */
class DomainReaderDependenciesV2(
    private val readerRepository: ReaderRepository,
    private val onOpenArticle: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val onCopy: (String) -> Unit = {},
    private val newSourceId: () -> String = { Uuid.random().toString() },
    private val nowMs: () -> Long = { currentTimeMs() },
) : ReaderDependenciesV2 {

    override fun observeSources(): Flow<List<ReaderSourceV2>> =
        readerRepository.getAllFeedSources().map { sources ->
            val now = nowMs()
            sources.map { it.toReaderSourceV2(now) }
        }

    override suspend fun recentArticles(
        limit: Int,
        offset: Int,
    ): Result<ReaderArticlePageV2> = runCatching {
        require(limit > 0) { "limit must be positive" }
        require(offset >= 0) { "offset must not be negative" }
        val now = nowMs()
        val rows = readerRepository.getRecentArticles(
            limit = limit.toLong(),
            offset = offset.toLong(),
        )
        ReaderArticlePageV2(
            items = rows.map { it.toReaderArticleV2(now) },
            hasMore = rows.size >= limit,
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

    override fun copyArticleLink(link: String) {
        if (link.isNotBlank()) onCopy(link)
    }

    override fun shareArticle(title: String, link: String) {
        if (title.isNotBlank() || link.isNotBlank()) onShare(title, link)
    }

    override fun copyText(text: String) {
        if (text.isNotBlank()) onCopy(text)
    }

    private companion object {
        const val DefaultRefreshIntervalMs = 3_600_000L
    }
}

internal fun FeedSource.toReaderSourceV2(nowMs: Long): ReaderSourceV2 = ReaderSourceV2(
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
