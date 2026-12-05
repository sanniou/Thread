package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.absoluteDateTimeLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.history.HistoryDependenciesV2
import ai.saniou.thread.v2.history.HistoryPageDataV2
import ai.saniou.thread.v2.history.HistoryQueryV2
import ai.saniou.thread.v2.history.HistoryRowV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [HistoryDependenciesV2].
 *
 * One call is one keyset read from [HistoryRepository.getHistoryPage]: the
 * [HistoryQueryV2.anchor] is the previous page's opaque token, the chip is the
 * repository's own `type` predicate, and the count comes from the same query
 * scope. A token minted for another chip is rejected by the repository as
 * `StalePageToken`, which the store turns into a restart.
 *
 * A row whose target was deleted is skipped by the repository, so `items` may be
 * shorter than the SQL page; `totalItems` is the count query's own number, not
 * `items.size`.
 */
class DomainHistoryDependenciesV2(
    private val historyRepository: HistoryRepository,
    private val readLaterWriter: ReadLaterWriterV2? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenRow: (HistoryRowV2) -> Unit = {},
) : HistoryDependenciesV2 {

    override suspend fun load(query: HistoryQueryV2): Result<HistoryPageDataV2> = runCatching {
        val typeFilter = query.filter.wireName
        val page = historyRepository.getHistoryPage(
            typeFilter = typeFilter,
            request = PageRequest(
                anchor = query.anchor,
                limit = PageSize,
                queryFingerprint = LocalPagingQueries.history(typeFilter),
            ),
        ).getOrThrow()
        val now = nowMs()
        HistoryPageDataV2(
            items = page.items.map { it.toRow(now) },
            nextToken = page.next,
            hasMore = page.hasMore,
            totalItems = (page.totalItems ?: page.items.size.toLong()).toInt(),
        )
    }

    override suspend fun remove(historyId: Long): Result<Unit> =
        historyRepository.removeFromHistory(historyId)

    override suspend fun clear(): Result<Unit> = runCatching {
        historyRepository.clearHistory()
    }

    override fun openRow(row: HistoryRowV2) = onOpenRow(row)

    override val supportsReadLater: Boolean get() = readLaterWriter != null

    /**
     * Saves the row's target, not the row: a history row's identity is
     * `(sourceId, targetId)`, and the title/excerpt are what the list shows now.
     */
    override suspend fun saveForLater(row: HistoryRowV2): Result<Unit> {
        val writer = readLaterWriter
            ?: return Result.failure(
                UnsupportedOperationException("稍后读尚未接入"),
            )
        val target = row.routeTarget()
            ?: return Result.failure(IllegalStateException("这条历史没有可保存的目标"))
        val (sourceId, targetId) = target
        val excerpt = when (val item = row.item) {
            is HistoryPost -> item.post.summary ?: item.post.content.take(160)
            is HistoryArticle -> item.article.description
        }
        return writer.save(
            sourceId = sourceId,
            sourceType = row.sourceTypeWire,
            targetId = targetId,
            title = row.title,
            excerpt = excerpt,
            url = null,
        ).map { }
    }

    private companion object {
        const val PageSize = 30
    }
}

/**
 * One history item as a row.
 *
 * Title, source and read flag come from the stored item itself: a topic's title
 * and source name, an article's title and the feed source name the history row
 * carries. `unread` is the stored marker (a topic is unread when `lastVisitedAt`
 * is absent; an article when `isRead` is false), never a guess.
 */
@OptIn(ExperimentalTime::class)
internal fun HistoryItem.toRow(nowMs: Long): HistoryRowV2 {
    val accessedMs = accessTime.toEpochMilliseconds()
    val relative = relativeTimeLabelV2(nowMs, accessedMs)
    val absolute = absoluteDateTimeLabelV2(accessedMs)
    return when (this) {
        is HistoryPost -> HistoryRowV2(
            item = this,
            title = post.title?.takeIf { it.isNotBlank() } ?: "帖子 ${post.id}",
            sourceName = post.sourceName.ifBlank { post.sourceId },
            relativeLabel = relative,
            absoluteLabel = absolute,
            unread = post.lastVisitedAt == null,
            source = SourceIdentityTableV2.accentFor(post.sourceId),
        )

        is HistoryArticle -> HistoryRowV2(
            item = this,
            title = article.title.takeIf { it.isNotBlank() } ?: "文章 ${article.id}",
            sourceName = sourceName.ifBlank { article.feedSourceId },
            relativeLabel = relative,
            absoluteLabel = absolute,
            unread = !article.isRead,
            source = ThreadSourceV2.Feed,
        )
    }
}

/** The destination a history row opens, or null when the row cannot be opened. */
internal fun HistoryRowV2.routeTarget(): Pair<String, String>? = when (val item = item) {
    is HistoryPost -> item.post.sourceId to item.post.id
    is HistoryArticle -> "feed" to item.article.id
}

/**
 * The `ReadLater.sourceType` value for this row: the same vocabulary the bookmark
 * writer uses (`Topic` / `Article`), so one saved target has one identity no
 * matter which surface saved it.
 */
internal val HistoryRowV2.sourceTypeWire: String
    get() = when (item) {
        is HistoryPost -> "Topic"
        is HistoryArticle -> "Article"
    }

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
