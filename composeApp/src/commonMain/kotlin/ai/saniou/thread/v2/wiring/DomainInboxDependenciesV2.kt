package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.model.block.ContentBlockTarget
import ai.saniou.thread.domain.inbox.NotificationSyncReport
import ai.saniou.thread.domain.inbox.NotificationSyncState
import ai.saniou.thread.domain.model.forum.Notice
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
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.NotificationConnector
import ai.saniou.thread.domain.usecase.notice.GetNoticeUseCase
import ai.saniou.thread.domain.usecase.notice.MarkNoticeAsReadUseCase
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.absoluteDateTimeLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxDayBucketV2
import ai.saniou.thread.v2.inbox.InboxFilterKindV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxMuteSourceV2
import ai.saniou.thread.v2.inbox.InboxNoticePortV2
import ai.saniou.thread.v2.inbox.InboxNoticeV2
import ai.saniou.thread.v2.inbox.InboxPageDataV2
import ai.saniou.thread.v2.inbox.InboxServerReadException
import ai.saniou.thread.v2.inbox.InboxServerReadFailureV2
import ai.saniou.thread.v2.inbox.InboxSyncPortV2
import ai.saniou.thread.v2.inbox.InboxSyncStatusV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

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
    private val registry: ConnectorRegistry? = null,
    override val notice: InboxNoticePortV2? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (InboxItemV2) -> Unit = {},
    private val onCopy: ((String) -> Unit)? = null,
    /** The reader's own block rules; the same matcher the reader and the feed use. */
    private val blockFilter: DomainContentBlockFilterV2 = DomainContentBlockFilterV2.Unsupported,
) : InboxDependenciesV2 {
    override val sync: InboxSyncPortV2? = notificationSync?.let { source ->
        object : InboxSyncPortV2 {
            override val status: Flow<InboxSyncStatusV2> = source.state.map { state ->
                state.toStatusV2(nowMs())
            }

            override suspend fun syncNow(): Result<Unit> = runCatching {
                source.syncNow()
            }
        }
    }

    override suspend fun loadPage(
        filter: InboxFilterKindV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<InboxPageDataV2> = runCatching {
        // Inbox rows name an actor, so the same rules that hide a floor hide a notification
        // from that person. One read per page; a failed read hides nothing.
        blockFilter.refresh()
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
            items = page.items
                .map { it.toInboxItem(now, names[it.sourceId]) }
                .filter { row -> blockFilter.hiddenReason(row.blockTargetV2()) == null },
            totalCount = (page.totalItems ?: page.items.size.toLong()).toInt(),
            counts = inboxPaging.getInboxFilterCounts(),
            nextToken = page.next,
            hasMore = page.hasMore,
        )
    }

    /**
     * An inbox row as the block matcher sees it.
     *
     * [InboxItemV2.actorName] is the only author identity a notification carries, so a user
     * rule matches that name; the text covers the row's own title and summary so a keyword
     * rule does not leak the mention it was meant to hide.
     */
    private fun InboxItemV2.blockTargetV2(): ContentBlockTarget = ContentBlockTarget(
        text = listOfNotNull(title, summary).joinToString("\n"),
        userName = actorName,
        sourceId = sourceId,
    )

    override suspend fun counts(): Result<InboxFilterCounts> =
        runCatching { inboxPaging.getInboxFilterCounts() }

    override suspend fun markRead(id: String, sourceId: String): Result<Unit> =
        runCatching {
            // The local write is the part the user asked for; it lands before the
            // server call so a network failure cannot lose the row's read state.
            inboxRepository.markRead(id, read = true)
            val connector = connectorFor(sourceId) ?: return@runCatching
            val notificationId = serverNotificationId(id, sourceId) ?: return@runCatching
            connector.markRead(notificationId).getOrElse { error ->
                throw InboxServerReadException(
                    failures = listOf(
                        serverFailure(
                            sourceId = sourceId,
                            notificationId = notificationId,
                            error = error,
                        ),
                    ),
                    cause = error,
                )
            }
        }

    override suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit> =
        runCatching {
            val domainFilter = filter.toDomainFilter()
            val sourceIds = inboxPaging.getUnreadSourceIds(domainFilter)
            val failures = mutableListOf<InboxServerReadFailureV2>()
            for (sourceId in sourceIds) {
                // The local filter is applied one source at a time, so the write the
                // user sees and the connector call below describe the same rows.
                inboxRepository.markAllRead(domainFilter.copy(sourceId = sourceId))
                val connector = connectorFor(sourceId) ?: continue
                connector.markAllRead().onFailure { error ->
                    failures += serverFailure(
                        sourceId = sourceId,
                        notificationId = null,
                        error = error,
                    )
                }
            }
            if (failures.isNotEmpty()) {
                throw InboxServerReadException(failures)
            }
        }

    override suspend fun retryServerRead(
        failure: InboxServerReadFailureV2,
    ): Result<Unit> = runCatching {
        val connector = connectorFor(failure.sourceId)
            ?: throw IllegalStateException("${failure.sourceName} 不支持服务器已读")
        val result = failure.notificationId
            ?.let { notificationId -> connector.markRead(notificationId) }
            ?: connector.markAllRead()
        result.getOrThrow()
    }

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

    /**
     * The connector only for a source that really advertises notifications and is
     * present in the runtime registry. A source without one (Tieba's mail rows,
     * local-only rows) is a local read, not a failure.
     */
    private fun connectorFor(sourceId: String): NotificationConnector? {
        val registry = registry ?: return null
        val source = registry.source(sourceId) ?: return null
        if (!source.capabilities.supportsNotifications) return null
        return registry.notifications(sourceId)
    }

    private suspend fun serverFailure(
        sourceId: String,
        notificationId: String?,
        error: Throwable,
    ): InboxServerReadFailureV2 = InboxServerReadFailureV2(
        sourceId = sourceId,
        sourceName = sourceName(sourceId),
        message = error.message ?: error::class.simpleName ?: "服务器未更新",
        notificationId = notificationId,
    )

    private suspend fun sourceName(sourceId: String): String =
        sourceRepository.getSource(sourceId)?.name
            ?: sourceRepository.observeAvailableSources().first()
                .firstOrNull { it.id == sourceId }?.name
            ?: sourceId

    override fun copyText(text: String): Result<Unit> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("没有可复制的链接"))
        val copy = onCopy
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(text) }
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
    dayBucket = inboxDayBucketV2(nowMs, occurredAt.toEpochMilliseconds()),
)

/**
 * Real calendar bucket: today / yesterday / earlier in the device time zone.
 * A future timestamp (clock skew) is today rather than a fake "更早".
 */
internal fun inboxDayBucketV2(
    nowEpochMs: Long,
    thenEpochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): InboxDayBucketV2 {
    val nowDate = kotlin.time.Instant.fromEpochMilliseconds(nowEpochMs)
        .toLocalDateTime(timeZone).date
    val thenDate = kotlin.time.Instant.fromEpochMilliseconds(thenEpochMs)
        .toLocalDateTime(timeZone).date
    val days = (nowDate.toEpochDays() - thenDate.toEpochDays()).coerceAtLeast(0L)
    return when (days) {
        0L -> InboxDayBucketV2.Today
        1L -> InboxDayBucketV2.Yesterday
        else -> InboxDayBucketV2.Earlier
    }
}

/** `{sourceId}:notif:{serverId}` -> `serverId`; any other local id has no server twin. */
internal fun serverNotificationId(eventId: String, sourceId: String): String? {
    val prefix = "$sourceId:notif:"
    if (!eventId.startsWith(prefix)) return null
    return eventId.removePrefix(prefix).takeIf { it.isNotBlank() }
}

/** Production notice port over the bound use cases; the payload has no URL or action field. */
class DomainInboxNoticePortV2(
    private val getNotice: GetNoticeUseCase,
    private val markNoticeRead: MarkNoticeAsReadUseCase,
    private val nowMs: () -> Long = { currentTimeMs() },
) : InboxNoticePortV2 {
    override fun observe(): Flow<InboxNoticeV2?> = flow {
        getNotice().collect { notice -> emit(notice?.toNoticeV2(nowMs())) }
    }

    override suspend fun markRead(id: String): Result<Unit> =
        runCatching { markNoticeRead(id) }
}

@OptIn(ExperimentalTime::class)
internal fun Notice.toNoticeV2(nowMs: Long): InboxNoticeV2 = InboxNoticeV2(
    id = id,
    content = content,
    timeLabel = relativeTimeLabelV2(nowMs, date.toEpochMilliseconds()),
    enabled = enable,
    read = isRead,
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
