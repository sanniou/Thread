package ai.saniou.thread.domain.inbox

import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Instant

/**
 * Outcome of one notification sync run, one entry per source that actually has a
 * [ai.saniou.thread.domain.source.NotificationConnector].
 *
 * [upsertedEvents] counts the rows written (insert *and* update), not "new
 * notifications": the repository upsert is idempotent, so a repeated run over an
 * unchanged page writes the same rows again.
 */
data class NotificationSyncReport(
    val syncedSourceIds: Set<String> = emptySet(),
    val upsertedEvents: Int = 0,
    /** Sources that advertise notifications but expose no connector, or are not signed in. */
    val skippedSourceIds: Set<String> = emptySet(),
    val failures: Map<String, String> = emptyMap(),
) {
    val hasFailures: Boolean get() = failures.isNotEmpty()
    val attemptedSources: Int get() = syncedSourceIds.size + failures.size
}

/** Live sync state for the Inbox status line; never a synthesized progress value. */
data class NotificationSyncState(
    val running: Boolean = false,
    val lastAttemptAt: Instant? = null,
    /** Last run with no failing source (a run that skipped every source also counts). */
    val lastSuccessAt: Instant? = null,
    /** Last run that had at least one failing source. */
    val lastFailureAt: Instant? = null,
    val lastReport: NotificationSyncReport? = null,
)

/**
 * Pulls server notifications from every source that advertises
 * `supportsNotifications` into the shared [ai.saniou.thread.domain.repository.InboxRepository].
 *
 * Lifecycle is idempotent: [start] runs one sync immediately and then every
 * [intervalMillis] while the app is open, [stop] cancels the loop. [syncNow] is
 * the manual refresh; a call that lands while a run is in flight returns the
 * in-flight/last report instead of queueing a second run.
 */
interface NotificationInboxSync {
    val state: StateFlow<NotificationSyncState>

    fun start()
    fun stop()

    suspend fun syncNow(): NotificationSyncReport
}
