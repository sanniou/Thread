package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.home.WorkbenchActivityItem
import ai.saniou.thread.v2.home.WorkbenchContinueItem
import ai.saniou.thread.v2.home.WorkbenchDiscoveryItem
import ai.saniou.thread.v2.home.WorkbenchHomeFeed
import ai.saniou.thread.v2.home.WorkbenchUnreadSourceItem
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
 *   resolved by [SourceIdentityTableV2] and the subtitle is derived from
 *   [SourceCapabilities] (no invented channel counts).
 * - unread rows come from [InboxRepository.observeSummary]`sourceCounts`, joined to
 *   the catalog by source id. Zero counts are skipped; counts for sources that are
 *   no longer in the catalog are dropped because Home cannot render a name/accent
 *   for them.
 * - activity rows come from [ActivityCenterRepository.observe] when that repository
 *   is supplied. Its snapshot is a bounded in-memory list, so no paging collector is
 *   involved.
 *
 * What is intentionally empty:
 * - continue-reading. `HistoryRepository` only exposes `PagingData` and has no
 *   bounded "recent N" query. Collecting it would need a Paging 3 bridge and would
 *   still be unbounded, so this adapter returns an empty flow instead of inventing
 *   progress or rows. Home renders its normal "no continue reading" state until a
 *   bounded history query exists.
 *
 * [refresh] is a read-through, not a content generator: `InboxRepository` has no
 * refresh command, so it re-reads the catalog and waits for one summary emission to
 * warm the stream. No rows are fabricated.
 */
class DomainWorkbenchHomeFeed(
    private val sourceRepository: SourceRepository,
    private val inboxRepository: InboxRepository,
    private val activityCenterRepository: ActivityCenterRepository? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
) : WorkbenchHomeFeed {

    override fun observeContinueReading(): Flow<List<WorkbenchContinueItem>> = flowOf(emptyList())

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
                        source = SourceIdentityTableV2.accentFor(source.id),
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
    }
}

private fun Source.toDiscovery(): WorkbenchDiscoveryItem = WorkbenchDiscoveryItem(
    id = id,
    name = name,
    detail = discoveryDetail(capabilities),
    source = SourceIdentityTableV2.accentFor(id),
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
        relativeTimeLabelV2(nowMs, occurredAtEpochMillis),
        summary.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")
    return WorkbenchActivityItem(
        id = id,
        title = title,
        meta = meta,
        source = SourceIdentityTableV2.accentFor(sourceId),
        // Only an action that needs the reader is treated as unread; running/failed
        // operations are surfaced by the status pill, not by a home row dot.
        unread = state == ActivityState.ACTION_REQUIRED,
    )
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
