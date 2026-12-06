package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.absoluteDateTimeLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.thread.v2.history.HistoryChannelV2
import ai.saniou.thread.v2.history.HistoryDependenciesV2
import ai.saniou.thread.v2.history.HistoryFilterV2
import ai.saniou.thread.v2.history.HistoryPageDataV2
import ai.saniou.thread.v2.history.HistoryQueryV2
import ai.saniou.thread.v2.history.HistoryRowV2
import kotlinx.coroutines.flow.first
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
    private val channelRepository: ai.saniou.thread.domain.repository.ChannelRepository? = null,
    private val fileService: UserDataFileService? = null,
    private val onCopyText: ((String) -> Unit)? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenRow: (HistoryRowV2) -> Unit = {},
    private val onOpenChannel: (HistoryChannelV2) -> Unit = {},
) : HistoryDependenciesV2 {

    override suspend fun load(query: HistoryQueryV2): Result<HistoryPageDataV2> = runCatching {
        val now = nowMs()
        // 发言 is not a `History.type`: it reads the local MyReply table. The page
        // still comes back as a keyset `Page<HistoryItem>`, so the same row mapper
        // and the same token rules apply.
        if (query.filter == HistoryFilterV2.Replies) {
            val page = historyRepository.getMyRepliesPage(
                PageRequest(
                    anchor = query.anchor,
                    limit = PageSize,
                    queryFingerprint = LocalPagingQueries.myReplies(),
                ),
            ).getOrThrow()
            return@runCatching HistoryPageDataV2(
                items = page.items.map { it.toRow(now) },
                nextToken = page.next,
                hasMore = page.hasMore,
                totalItems = (page.totalItems ?: page.items.size.toLong()).toInt(),
            )
        }
        val typeFilter = query.filter.wireName
        val page = historyRepository.getHistoryPage(
            typeFilter = typeFilter,
            request = PageRequest(
                anchor = query.anchor,
                limit = PageSize,
                queryFingerprint = LocalPagingQueries.history(typeFilter),
            ),
        ).getOrThrow()
        HistoryPageDataV2(
            items = page.items.map { it.toRow(now) },
            nextToken = page.next,
            hasMore = page.hasMore,
            totalItems = (page.totalItems ?: page.items.size.toLong()).toInt(),
        )
    }

    override suspend fun removeReply(replyId: String): Result<Unit> =
        historyRepository.removeMyReply(replyId)

    override suspend fun recentChannels(): List<HistoryChannelV2> {
        val repository = channelRepository ?: return emptyList()
        return runCatching {
            repository.getRecentChannelVisits(limit = 8).first().map { entry ->
                HistoryChannelV2(
                    sourceId = entry.sourceId,
                    channelId = entry.channelId,
                    name = entry.name,
                    visitedAtMs = entry.visitedAt,
                    source = SourceIdentityTableV2.accentFor(entry.sourceId),
                )
            }
        }.getOrDefault(emptyList())
    }

    override fun openChannel(channel: HistoryChannelV2) = onOpenChannel(channel)

    /**
     * Markdown export of exactly the rows passed in.
     *
     * The file service is the host's own save dialog; a host without one gets the
     * payload on the clipboard, and a host with neither gets a failure. The
     * message always names the real row count and the real destination.
     */
    override suspend fun exportMarkdown(rows: List<HistoryRowV2>): Result<String> {
        if (rows.isEmpty()) return Result.failure(IllegalStateException("没有可导出的历史"))
        val now = nowMs()
        val markdown = buildString {
            appendLine("# 浏览历史")
            appendLine()
            appendLine("导出时间：${absoluteDateTimeLabelV2(now)}")
            appendLine("条数：${rows.size}（仅包含当前已加载的行）")
            appendLine()
            rows.forEach { row ->
                val kind = when (row.item) {
                    is HistoryPost -> "帖子"
                    is HistoryReply -> "发言"
                    is HistoryArticle -> "文章"
                }
                append("- ${row.absoluteLabel} · $kind · ${row.title} · ${row.sourceName}")
                val target = row.routeTarget()
                if (target != null) append(" · ${target.first}/${target.second}")
                appendLine()
            }
        }
        val fileName = "thread-history-${now}.md"
        val writer = fileService
        if (writer != null) {
            return writer.exportText(fileName, markdown).map { path ->
                "已导出 ${rows.size} 条历史到 $path"
            }
        }
        val copy = onCopyText
            ?: return Result.failure(IllegalStateException("当前宿主没有保存文件或剪贴板入口"))
        copy(markdown)
        return Result.success("当前宿主没有保存文件入口，已复制 ${rows.size} 条历史到剪贴板")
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
            is HistoryReply -> item.excerpt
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

        is HistoryReply -> HistoryRowV2(
            item = this,
            title = topicTitle.takeIf { it.isNotBlank() } ?: "回复",
            sourceName = sourceId,
            relativeLabel = relative,
            absoluteLabel = absolute,
            // A local record of a reply the user posted is never "unread".
            unread = false,
            source = SourceIdentityTableV2.accentFor(sourceId),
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
    is HistoryReply -> item.sourceId to item.topicId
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
        is HistoryReply -> "Topic"
        is HistoryArticle -> "Article"
    }

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
