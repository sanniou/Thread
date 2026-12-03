package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Production [InboxDependenciesV2].
 *
 * Rows come from the bounded [InboxRepository.observeRecent] query; source names
 * and accents are joined from the live catalog. Relative time is formatted in the
 * mapper so the page renders no clocks.
 */
class DomainInboxDependenciesV2(
    private val inboxRepository: InboxRepository,
    private val sourceRepository: SourceRepository,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (InboxItemV2) -> Unit = {},
) : InboxDependenciesV2 {

    override fun observe(limit: Int): Flow<List<InboxItemV2>> = combine(
        inboxRepository.observeRecent(limit),
        sourceRepository.observeAvailableSources(),
    ) { events, sources ->
        val names = sources.associate { it.id to it.name }
        val now = nowMs()
        events.map { event -> event.toInboxItem(now, names[event.sourceId]) }
    }

    override suspend fun markRead(id: String): Result<Unit> =
        runCatching { inboxRepository.markRead(id, read = true) }

    override suspend fun markAllRead(): Result<Unit> =
        runCatching { inboxRepository.markAllRead(InboxFilter()) }

    override suspend fun delete(id: String): Result<Unit> =
        runCatching { inboxRepository.delete(id) }

    override suspend fun restore(event: InboxEvent): Result<Unit> =
        runCatching { inboxRepository.upsert(event) }

    override fun openItem(item: InboxItemV2) = onOpenItem(item)
}

@OptIn(ExperimentalTime::class)
internal fun InboxEvent.toInboxItem(nowMs: Long, sourceName: String?): InboxItemV2 = InboxItemV2(
    event = this,
    sourceName = sourceName?.takeIf { it.isNotBlank() } ?: sourceId,
    timeLabel = relativeTimeLabelV2(nowMs, occurredAt.toEpochMilliseconds()),
    read = isRead,
    source = SourceIdentityTableV2.accentFor(sourceId),
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
