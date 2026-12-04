package ai.saniou.thread.v2.app

import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import kotlinx.coroutines.CancellationException

/**
 * One real background refresh cycle for the v2 root.
 *
 * The legacy shell ran the reader schedule, a social refresh and the Tieba inbox
 * writer from its fallback bridge. The v2 graph has no social surface, so only the
 * collaborators it really owns are run here: the reader scheduler's due refresh,
 * the server-notification sync and the Tieba reply/at/agree writer (which is a
 * plain inbox writer and no-ops when no BDUSS is stored).
 *
 * Each collaborator is isolated: a failing source in one does not skip the others.
 * Cancellation is always rethrown so stopping the app cannot be swallowed.
 */
class ThreadV2BackgroundRefreshCycle(
    private val readerScheduler: ReaderRefreshScheduler,
    private val notificationSync: NotificationInboxSync?,
    /** Tieba inbox writer; null when the graph has no binding. */
    private val refreshTiebaInbox: (suspend () -> Unit)? = null,
) {
    suspend fun refreshOnce() {
        runIndependently { readerScheduler.refreshDueNow() }
        runIndependently { notificationSync?.syncNow() }
        runIndependently { refreshTiebaInbox?.invoke() }
    }

    private suspend fun runIndependently(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Background ticks have no surface to report to; each collaborator
            // already records its own failure (scheduler state / sync report).
        }
    }
}
