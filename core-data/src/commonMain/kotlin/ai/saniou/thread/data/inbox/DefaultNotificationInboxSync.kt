package ai.saniou.thread.data.inbox

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.inbox.NotificationSyncReport
import ai.saniou.thread.domain.inbox.NotificationSyncState
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.NotificationItem
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.NotificationConnector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlin.coroutines.coroutineContext
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The real v2 notification sync loop.
 *
 * For every catalog source that advertises `supportsNotifications` it asks
 * [ConnectorRegistry] for a [NotificationConnector], reads the recent slice
 * (`getRecentNotifications(limit=30, silent=false)`) and writes each
 * notification into [InboxRepository] with the sync upsert policy, so local read
 * and mute state survives a re-sync.
 *
 * Sources fail independently: one broken connector never stops the others and
 * never aborts the run. Sources that advertise the capability but expose no
 * connector (a conformance bug) and sources without a signed-in account are
 * skipped and reported instead of being counted as failures. Nothing is deleted:
 * a notification that dropped out of the latest page keeps its stored row.
 */
class DefaultNotificationInboxSync(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val inboxRepository: InboxRepository,
    private val limit: Int = DEFAULT_LIMIT,
    private val intervalMillis: Long = DEFAULT_INTERVAL_MILLIS,
    /** A source with no signed-in account cannot have server notifications. */
    private val isSignedIn: suspend (String) -> Boolean = { true },
    private val now: () -> Instant = { Clock.System.now() },
) : NotificationInboxSync {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val runMutex = Mutex()
    private val mutableState = MutableStateFlow(NotificationSyncState())
    override val state: StateFlow<NotificationSyncState> = mutableState.asStateFlow()

    private var loopJob: Job? = null

    override fun start() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (coroutineContext.isActive) {
                syncNow()
                delay(intervalMillis)
            }
        }
    }

    override fun stop() {
        loopJob?.cancel()
        loopJob = null
        mutableState.update { it.copy(running = false) }
    }

    override suspend fun syncNow(): NotificationSyncReport {
        // A manual refresh that lands mid-run reports the run already in flight
        // instead of stacking a second network pass behind it.
        if (!runMutex.tryLock()) return mutableState.value.lastReport ?: NotificationSyncReport()
        return try {
            syncLocked()
        } finally {
            runMutex.unlock()
        }
    }

    private suspend fun syncLocked(): NotificationSyncReport {
        mutableState.update { it.copy(running = true, lastAttemptAt = now()) }
        val report = runCatching { syncEverySource() }.getOrElse { error ->
            NotificationSyncReport(
                failures = mapOf("sync" to (error.message ?: error.cause?.message ?: "通知同步失败")),
            )
        }
        val finishedAt = now()
        mutableState.update { current ->
            current.copy(
                running = false,
                lastSuccessAt = if (report.hasFailures) current.lastSuccessAt else finishedAt,
                lastFailureAt = if (report.hasFailures) finishedAt else current.lastFailureAt,
                lastReport = report,
            )
        }
        return report
    }

    private suspend fun syncEverySource(): NotificationSyncReport {
        val candidates = sourceRepository.getAvailableSources()
            .filter { it.capabilities.supportsNotifications }

        val results = supervisorScope {
            candidates.map { source ->
                async { source.id to syncSource(source) }
            }.awaitAll()
        }

        val synced = mutableSetOf<String>()
        val skipped = mutableSetOf<String>()
        val failures = LinkedHashMap<String, String>()
        var upserted = 0
        results.forEach { (sourceId, outcome) ->
            when (outcome) {
                is SourceOutcome.Synced -> {
                    synced += sourceId
                    upserted += outcome.events
                }

                SourceOutcome.Skipped -> skipped += sourceId
                is SourceOutcome.Failed -> failures[sourceId] = outcome.message
            }
        }
        return NotificationSyncReport(
            syncedSourceIds = synced,
            upsertedEvents = upserted,
            skippedSourceIds = skipped,
            failures = failures,
        )
    }

    private suspend fun syncSource(source: Source): SourceOutcome {
        val connector = registry.notifications(source.id) ?: return SourceOutcome.Skipped
        if (!signedIn(source.id)) return SourceOutcome.Skipped
        return runCatching { upsertPage(source, connector) }.fold(
            onSuccess = { SourceOutcome.Synced(it) },
            onFailure = { error ->
                SourceOutcome.Failed(error.message ?: error::class.simpleName ?: "同步失败")
            },
        )
    }

    private suspend fun signedIn(sourceId: String): Boolean =
        runCatching { isSignedIn(sourceId) }.getOrDefault(false)

    private suspend fun upsertPage(source: Source, connector: NotificationConnector): Int {
        val page = connector.getRecentNotifications(limit = limit, silent = false).getOrThrow()
        var written = 0
        page.items.forEach { item ->
            inboxRepository.upsertSynced(
                notificationToInboxEvent(
                    sourceId = source.id,
                    sourceName = source.name,
                    item = item,
                ),
            )
            written += 1
        }
        return written
    }

    private sealed interface SourceOutcome {
        data class Synced(val events: Int) : SourceOutcome
        data object Skipped : SourceOutcome
        data class Failed(val message: String) : SourceOutcome
    }

    private companion object {
        const val DEFAULT_LIMIT = 30
        const val DEFAULT_INTERVAL_MILLIS = 60_000L
    }
}

/** Stable, source-prefixed event id: the same server notification maps to one row. */
internal fun notificationEventId(sourceId: String, notificationId: String): String =
    "$sourceId:notif:$notificationId"

/**
 * Discourse `notification_type` → [InboxKind]. Only types whose meaning is
 * documented are mapped; every other type (badges, bookmarks, reminders, reactions,
 * plugin-owned ids) and every unknown id falls back to [InboxKind.SYSTEM] instead
 * of being guessed into a reply or a mention.
 *
 * 1 mentioned · 15 group_mentioned · 29 chat_mention → MENTION
 * 2 replied · 3 quoted · 40 following_replied → REPLY
 * 5 liked · 19 liked_consolidated → LIKE
 * 9 posted · 13 invited_to_topic · 17 watching_first_post · 18 topic_reminder ·
 * 41 following_created_topic · 42 circles_new_topic → SUBSCRIPTION_UPDATE
 *
 * 25 `reaction` deliberately stays SYSTEM: discourse-reactions is a plugin whose
 * payload may be any emoji, so "a reaction happened" is not the same claim as
 * "someone liked your post".
 */
internal fun inboxKindForNotificationType(typeId: Int): InboxKind = when (typeId) {
    1, 15, 29 -> InboxKind.MENTION
    2, 3, 40 -> InboxKind.REPLY
    5, 19 -> InboxKind.LIKE
    9, 13, 17, 18, 41, 42 -> InboxKind.SUBSCRIPTION_UPDATE
    else -> InboxKind.SYSTEM
}

/**
 * Maps one [NotificationItem] onto a real [InboxEvent]. Only fields the payload
 * actually carries are used:
 *
 * - id → [notificationEventId] (`{sourceId}:notif:{notificationId}`);
 * - `typeId` → [inboxKindForNotificationType];
 * - title = the source's title (`fancy_title`/topic title), falling back to the
 *   payload's `topic_title` and then to an honest `"{sourceName} 通知"` label;
 * - summary = "", because a notification payload carries no body text (the
 *   dialog/row shows the kind badge and the actor instead);
 * - reference = the topic (`TOPIC`), plus the canonical URL when the source built
 *   one; a notification without a topic id gets no reference at all;
 * - read → `readAt = createdAt` (the payload has no read timestamp) so the row
 *   is read without inventing a clock value;
 * - priority = 2 for `high_priority`, else 0.
 */
internal fun notificationToInboxEvent(
    sourceId: String,
    sourceName: String,
    item: NotificationItem,
): InboxEvent {
    val topicId = item.topicId?.takeIf { it.isNotBlank() }
    return InboxEvent(
        id = notificationEventId(sourceId, item.id),
        kind = inboxKindForNotificationType(item.typeId),
        sourceId = sourceId,
        title = item.title?.takeIf { it.isNotBlank() }
            ?: item.data["topic_title"]?.takeIf { it.isNotBlank() }
            ?: "$sourceName 通知",
        summary = "",
        reference = topicId?.let { id ->
            ContentReference(
                kind = ContentReferenceKind.TOPIC,
                id = id,
                sourceId = sourceId,
                canonicalUrl = item.canonicalUrl?.takeIf { it.isNotBlank() },
            )
        },
        occurredAt = item.createdAt,
        readAt = item.createdAt.takeIf { item.read },
        muted = false,
        priority = if (item.highPriority) HIGH_PRIORITY else 0,
        actorName = item.actorUsername?.takeIf { it.isNotBlank() },
    )
}

/** Sorts a high-priority notification above ordinary rows (InboxEvent allows 0..3). */
private const val HIGH_PRIORITY = 2
