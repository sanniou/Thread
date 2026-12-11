package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.home.WorkbenchActivityItem
import ai.saniou.thread.feature.home.WorkbenchContinueItem
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.feature.wiring.listHeading
import ai.saniou.thread.feature.home.WorkbenchDiscoveryItem
import ai.saniou.thread.feature.home.WorkbenchHomeFeed
import ai.saniou.thread.feature.home.WorkbenchUnreadSourceItem
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Production [WorkbenchHomeFeed] backed by the real repositories.
 *
 * What is real:
 * - discoveries come from [SourceRepository.observeAvailableSources]; the accent is
 *   resolved by [SourceIdentityTable] and the subtitle is derived from
 *   [SourceCapabilities] (no invented channel counts).
 * - unread rows come from [InboxRepository.observeSummary]`sourceCounts`, joined to
 *   the catalog by source id. Zero counts are skipped; counts for sources that are
 *   no longer in the catalog are dropped because Home cannot render a name/accent
 *   for them.
 * - continue-reading rows come from [HistoryRepository.observeRecent]: a bounded
 *   SQL read (newest `accessTime` first), mapped to posts/articles. The domain has
 *   no per-item reading-position field, so [WorkbenchContinueItem.progress] stays
 *   `0f` (Home paints no progress rule) and the meta line is the neutral "最近阅读"
 *   plus the real relative access time — no percentage is invented.
 * - activity rows come from [ActivityCenterRepository.observe] when that repository
 *   is supplied. Its snapshot is a bounded in-memory list, so no paging collector is
 *   involved.
 *
 * [refresh] is a read-through, not a content generator: `InboxRepository` has no
 * refresh command, so it re-reads the catalog and waits for one summary emission to
 * warm the stream. No rows are fabricated.
 */
class DomainWorkbenchHomeFeed(
    private val sourceRepository: SourceRepository,
    private val inboxRepository: InboxRepository,
    private val historyRepository: HistoryRepository,
    private val activityCenterRepository: ActivityCenterRepository? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
) : WorkbenchHomeFeed {

    override fun observeContinueReading(): Flow<List<WorkbenchContinueItem>> =
        historyRepository.observeRecent(ContinueReadingLimit).map { items ->
            val now = nowMs()
            items.mapNotNull { item -> item.toContinueItem(now) }
        }

    override fun observeUnreadSources(): Flow<List<WorkbenchUnreadSourceItem>> =
        combine(
            sourceRepository.observeAvailableSources(),
            inboxRepository.observeSummary(),
        ) { sources, summary ->
            val byId = sources.associateBy { it.id }
            summary.sourceCounts
                .asSequence()
                .filter { count -> count.unread > 0 }
                .mapNotNull { count ->
                    val source = byId[count.sourceId] ?: return@mapNotNull null
                    WorkbenchUnreadSourceItem(
                        sourceId = source.id,
                        name = source.name,
                        source = SourceIdentityTable.accentFor(source.id),
                        unread = count.unread,
                    )
                }
                .sortedByDescending { item -> item.unread }
                .toList()
        }

    override fun observeActivity(): Flow<List<WorkbenchActivityItem>> {
        val repository = activityCenterRepository ?: return flowOf(emptyList())
        return combine(
            sourceRepository.observeAvailableSources(),
            repository.observe(),
        ) { sources, snapshot ->
            val sourceNames = sources.associate { source -> source.id to source.name }
            val now = nowMs()
            snapshot.items
                .sortedByDescending { item -> item.occurredAtEpochMillis }
                .take(MaxActivityItems)
                .map { item -> item.toWorkbenchActivity(now, sourceNames) }
        }
    }

    override fun observeDiscoveries(): Flow<List<WorkbenchDiscoveryItem>> =
        sourceRepository.observeAvailableSources().map { sources ->
            sources.map { source -> source.toDiscovery() }
        }

    override suspend fun refresh() {
        sourceRepository.getAvailableSources()
        inboxRepository.observeSummary().firstOrNull()
    }

    private companion object {
        const val MaxActivityItems = 6
        const val ContinueReadingLimit = 12
    }
}

/**
 * Real history row -> Home row. Only the two domain history shapes exist, so the
 * `else` is unreachable; an unknown shape is skipped instead of inventing a row.
 */
@OptIn(ExperimentalTime::class)
private fun HistoryItem.toContinueItem(nowMs: Long): WorkbenchContinueItem? {
    val accessMs = accessTime.toEpochMilliseconds()
    return when (this) {
        is HistoryPost -> WorkbenchContinueItem(
            id = post.id,
            title = listHeading(
                title = post.title,
                body = post.summary?.takeIf { it.isNotBlank() } ?: post.content,
                usesPlaceholderSentinels = post.sourceId == SourceType.NMB.value,
            )?.text.orEmpty(),
            sourceId = post.sourceId,
            sourceName = post.sourceName.ifBlank { post.sourceId },
            source = SourceIdentityTable.accentFor(post.sourceId),
            // No reading-position field in the domain; do not invent a percentage.
            progress = 0f,
            meta = "最近阅读 · " + relativeTimeLabel(nowMs, accessMs),
        )

        is ai.saniou.thread.domain.model.history.HistoryReply -> null

        is HistoryArticle -> WorkbenchContinueItem(
            id = article.id,
            title = article.title.ifBlank { "无标题文章" },
            sourceId = article.feedSourceId,
            sourceName = sourceName.ifBlank { article.feedSourceId },
            source = SourceIdentityTable.accentFor(article.feedSourceId),
            progress = 0f,
            meta = "最近阅读 · " + relativeTimeLabel(nowMs, accessMs),
        )
    }
}

private fun Source.toDiscovery(): WorkbenchDiscoveryItem = WorkbenchDiscoveryItem(
    id = id,
    name = name,
    detail = discoveryDetail(capabilities),
    source = SourceIdentityTable.accentFor(id),
    // Channel counts are not part of the catalog snapshot; Home omits a zero count.
    count = 0,
)

/** Capability-derived subtitle for a discovery row; never a fabricated channel count. */
internal fun discoveryDetail(capabilities: SourceCapabilities): String {
    val parts = buildList {
        if (capabilities.supportsFeedAggregation) add("聚合信息流")
        if (capabilities.supportsChannelCatalog) add("板块")
        if (capabilities.supportsSearch) add("搜索")
        if (capabilities.supportsTopicCreation) add("发帖")
        if (capabilities.supportsReplies) add("回复")
    }
    return parts.ifEmpty { listOf("只读") }.joinToString(" · ")
}

@OptIn(ExperimentalTime::class)
private fun ActivityItem.toWorkbenchActivity(
    nowMs: Long,
    sourceNames: Map<String, String>,
): WorkbenchActivityItem {
    val sourceId = sourceId.orEmpty()
    val meta = listOfNotNull(
        sourceNames[sourceId],
        relativeTimeLabel(nowMs, occurredAtEpochMillis),
        summary.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")
    return WorkbenchActivityItem(
        id = id,
        title = title,
        meta = meta,
        source = SourceIdentityTable.accentFor(sourceId),
        // Only an action that needs the reader is treated as unread; running/failed
        // operations are surfaced by the status pill, not by a home row dot.
        unread = state == ActivityState.ACTION_REQUIRED,
        // The row carries the repository's own actions and deep link instead of a
        // made-up destination; Home renders a button only when one exists.
        state = state,
        primaryAction = primaryAction,
        deepLink = deepLink,
    )
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
