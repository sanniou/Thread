package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.inbox.NotificationSyncReport
import ai.saniou.thread.domain.inbox.NotificationSyncState
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.absoluteDateTimeLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxFilterKindV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxMuteSourceV2
import ai.saniou.thread.v2.inbox.InboxPageDataV2
import ai.saniou.thread.v2.inbox.InboxSyncPortV2
import ai.saniou.thread.v2.inbox.InboxSyncStatusV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Production [InboxDependenciesV2].
 *
 * - A page is one keyset read from [InboxPagingRepository] with the repository's
 *   own total, so "load more" continues after the previous page's token rather
 *   than re-counting rows; the total is shown, never used to infer "more". The chip is mapped to a repository filter (unread / mention /
 *   the SYSTEM+ANNOUNCEMENT pair), never to a client-side row filter.
 * - Chip counts come from a database aggregate, not from the loaded window.
 * - Source names and accents are joined from the live catalog; relative + absolute
 *   time labels are formatted here so the page renders no clocks.
 * - Mute reads the stored source preference rows and writes through
 *   [InboxRepository.setSourceMuted], which also mutes the stored events so the
 *   inbox query excludes them.
 * - [notificationSync] is the app-root sync loop; the page only sees its real
 *   status and can ask for one pass through [sync]. Null keeps both hidden.
 */
class DomainInboxDependenciesV2(
    private val inboxRepository: InboxRepository,
    private val sourceRepository: SourceRepository,
    private val inboxPaging: InboxPagingRepository,
    private val notificationSync: NotificationInboxSync? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (InboxItemV2) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
) : InboxDependenciesV2 {
    override val sync: InboxSyncPortV2? = notificationSync?.let { source ->
        object : InboxSyncPortV2 {
            override val status: Flow<InboxSyncStatusV2> = source.state.map { state ->
                state.toStatusV2(nowMs())
            }

            override suspend fun syncNow(): Result<Unit> = runCatching {
                source.syncNow()
                Unit
            }
        }
    }

    override suspend fun loadPage(
        filter: InboxFilterKindV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<InboxPageDataV2> = runCatching {
        val names = sourceNames()
        val domainFilter = filter.toDomainFilter()
        val page = inboxPaging.getInboxPage(
            filter = domainFilter,
            request = PageRequest(
                anchor = anchor,
                limit = limit,
                queryFingerprint = LocalPagingQueries.inbox(domainFilter),
            ),
        ).getOrThrow()
        val now = nowMs()
        InboxPageDataV2(
            items = page.items.map { it.toInboxItem(now, names[it.sourceId]) },
            totalCount = (page.totalItems ?: page.items.size.toLong()).toInt(),
            counts = inboxPaging.getInboxFilterCounts(),
            nextToken = page.next,
            hasMore = page.hasMore,
        )
    }

    override suspend fun counts(): Result<InboxFilterCounts> =
        runCatching { inboxPaging.getInboxFilterCounts() }

    override suspend fun markRead(id: String): Result<Unit> =
        runCatching { inboxRepository.markRead(id, read = true) }

    override suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit> =
        runCatching { inboxRepository.markAllRead(filter.toDomainFilter()) }

    override suspend fun delete(id: String): Result<Unit> =
        runCatching { inboxRepository.delete(id) }

    override suspend fun restore(event: InboxEvent): Result<Unit> =
        runCatching { inboxRepository.upsert(event) }

    override suspend fun muteSources(): Result<List<InboxMuteSourceV2>> = runCatching {
        val muted = inboxPaging.observeMutedSourceIds().first()
        sourceRepository.observeAvailableSources().first().map { source ->
            InboxMuteSourceV2(
                sourceId = source.id,
                name = source.name,
                muted = source.id in muted,
                accent = SourceIdentityTableV2.accentFor(source.id),
            )
        }
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        runCatching { inboxRepository.setSourceMuted(sourceId, muted) }

    override fun openItem(item: InboxItemV2) = onOpenItem(item)

    override fun copyText(text: String) {
        if (text.isNotBlank()) onCopy(text)
    }

    private suspend fun sourceNames(): Map<String, String> =
        runCatching {
            sourceRepository.observeAvailableSources().first().associate { it.id to it.name }
        }.getOrDefault(emptyMap())
}

/** The four chips as real repository filters. */
internal fun InboxFilterKindV2.toDomainFilter(): InboxFilter = when (this) {
    InboxFilterKindV2.All -> InboxFilter()
    InboxFilterKindV2.Unread -> InboxFilter(unreadOnly = true)
    InboxFilterKindV2.Mentions -> InboxFilter(kind = InboxKind.MENTION)
    InboxFilterKindV2.System -> InboxFilter(systemOnly = true)
}

@OptIn(ExperimentalTime::class)
internal fun InboxEvent.toInboxItem(nowMs: Long, sourceName: String?): InboxItemV2 = InboxItemV2(
    event = this,
    sourceName = sourceName?.takeIf { it.isNotBlank() } ?: sourceId,
    timeLabel = relativeTimeLabelV2(nowMs, occurredAt.toEpochMilliseconds()),
    absoluteTimeLabel = absoluteDateTimeLabelV2(occurredAt.toEpochMilliseconds()),
    read = isRead,
    source = SourceIdentityTableV2.accentFor(sourceId),
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()

/**
 * The sync state as the header renders it: no invented progress, and only the last
 * run's own failures. Failures keep the source id, so the copy names the source
 * that actually failed.
 */
internal fun NotificationSyncState.toStatusV2(nowEpochMs: Long): InboxSyncStatusV2 {
    val report: NotificationSyncReport? = lastReport
    return InboxSyncStatusV2(
        running = running,
        lastSuccessLabel = lastSuccessAt?.let { instant ->
            relativeTimeLabelV2(nowEpochMs, instant.toEpochMilliseconds())
        },
        failureMessage = report?.failures
            ?.entries
            ?.sortedBy { it.key }
            ?.joinToString("；") { (sourceId, message) -> "$sourceId: $message" }
            ?.takeIf { it.isNotBlank() },
        upserted = report?.upsertedEvents ?: 0,
    )
}
