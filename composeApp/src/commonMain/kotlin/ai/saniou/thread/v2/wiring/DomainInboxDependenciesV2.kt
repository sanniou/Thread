package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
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
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.first

/**
 * Production [InboxDependenciesV2].
 *
 * - A page is one `LIMIT/OFFSET` read from [InboxPagingRepository] with the
 *   repository's own total, so "load more" is real paging rather than a bounded
 *   recent list. The chip is mapped to a repository filter (unread / mention /
 *   the SYSTEM+ANNOUNCEMENT pair), never to a client-side row filter.
 * - Chip counts come from a database aggregate, not from the loaded window.
 * - Source names and accents are joined from the live catalog; relative + absolute
 *   time labels are formatted here so the page renders no clocks.
 * - Mute reads the stored source preference rows and writes through
 *   [InboxRepository.setSourceMuted], which also mutes the stored events so the
 *   inbox query excludes them.
 */
class DomainInboxDependenciesV2(
    private val inboxRepository: InboxRepository,
    private val sourceRepository: SourceRepository,
    private val inboxPaging: InboxPagingRepository,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (InboxItemV2) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
) : InboxDependenciesV2 {

    override suspend fun loadPage(
        filter: InboxFilterKindV2,
        offset: Int,
        limit: Int,
    ): Result<InboxPageDataV2> = runCatching {
        val names = sourceNames()
        val page = inboxPaging.getInboxPage(filter.toDomainFilter(), limit = limit, offset = offset)
        val now = nowMs()
        InboxPageDataV2(
            items = page.items.map { it.toInboxItem(now, names[it.sourceId]) },
            totalCount = page.total,
            counts = inboxPaging.getInboxFilterCounts(),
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
