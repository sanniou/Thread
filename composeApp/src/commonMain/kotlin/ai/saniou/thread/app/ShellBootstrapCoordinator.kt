package ai.saniou.thread.app

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Inbox notification copy resolved by the composition root (keeps holders Compose-free). */
sealed interface ShellNotificationText {
    data object InboxTitle : ShellNotificationText
    data object SingleUnread : ShellNotificationText
    data class MultipleUnread(val delta: Int) : ShellNotificationText
}

fun interface ShellNotificationTextResolver {
    suspend fun resolve(text: ShellNotificationText): String
}

/**
 * Narrow collaborators of [ShellBootstrapCoordinator]. `observeInboxSummary` and
 * `fallbackRefresh` are plain lambdas so tests do not have to fake the full inbox repository or
 * the Tieba/social sources behind the fallback refresh.
 */
data class ShellBootstrapDependencies(
    val readerScheduler: ReaderRefreshScheduler,
    /** Platform-installed lifecycle bridge; a fixed-interval bridge is used when null. */
    val backgroundRefreshBridge: BackgroundRefreshBridge?,
    /** One fallback refresh cycle, run on a fixed interval when no platform bridge is installed. */
    val fallbackRefresh: suspend () -> Unit,
    val observeInboxSummary: () -> Flow<InboxSummary>,
    val notificationService: SystemNotificationService?,
    val notificationTexts: ShellNotificationTextResolver,
    val refreshIntervalMillis: Long = DEFAULT_REFRESH_INTERVAL_MILLIS,
) {
    companion object {
        const val DEFAULT_REFRESH_INTERVAL_MILLIS = 15 * 60 * 1000L
    }
}

/**
 * Owns the shell's long-lived background concerns that used to live inline in `AppStateHolder`:
 * the reader refresh schedule + platform refresh bridge, and the inbox unread notification
 * bootstrap. Lifecycle is idempotent: repeated [start]/[stop] never double-start or double-stop.
 *
 * Behavior preserved from `AppStateHolder`:
 * - `start()` starts the reader scheduler and either the platform bridge or the fixed-interval one;
 * - the inbox notification only fires when a service exists, on the first unread increase, and the
 *   copy differs for a single vs. multiple new notifications;
 * - `stop()` tears down the bridge, the scheduler and the notification collector.
 */
class ShellBootstrapCoordinator(
    private val dependencies: ShellBootstrapDependencies,
    private val scope: CoroutineScope,
) {
    private var started = false
    private var activeBridge: BackgroundRefreshBridge? = null
    private var notificationsJob: Job? = null

    fun start() {
        if (started) return
        started = true
        dependencies.readerScheduler.start()
        val bridge = dependencies.backgroundRefreshBridge ?: IntervalRefreshBridge(
            scope = scope,
            intervalMillis = dependencies.refreshIntervalMillis,
            refresh = dependencies.fallbackRefresh,
        )
        bridge.start()
        activeBridge = bridge
        notificationsJob = scope.launch { observeInboxNotifications() }
    }

    fun stop() {
        if (!started) return
        started = false
        activeBridge?.stop()
        activeBridge = null
        dependencies.readerScheduler.stop()
        notificationsJob?.cancel()
        notificationsJob = null
    }

    private suspend fun observeInboxNotifications() {
        val service = dependencies.notificationService ?: return
        var lastUnread = -1
        dependencies.observeInboxSummary().collect { summary ->
            if (lastUnread >= 0 && summary.unread > lastUnread) {
                val delta = summary.unread - lastUnread
                service.notify(
                    title = dependencies.notificationTexts.resolve(ShellNotificationText.InboxTitle),
                    body = if (delta == 1) {
                        dependencies.notificationTexts.resolve(ShellNotificationText.SingleUnread)
                    } else {
                        dependencies.notificationTexts.resolve(ShellNotificationText.MultipleUnread(delta))
                    },
                    deepLink = "thread://inbox",
                    notificationId = "inbox-unread",
                )
            }
            lastUnread = summary.unread
        }
    }
}

/**
 * Desktop/mobile fallback when the platform shell did not install a lifecycle bridge: runs one
 * refresh cycle immediately, then every [intervalMillis]. Identical behavior to the former
 * `AppStateHolder.IntervalRefreshBridge`.
 */
private class IntervalRefreshBridge(
    private val scope: CoroutineScope,
    private val intervalMillis: Long,
    private val refresh: suspend () -> Unit,
) : BackgroundRefreshBridge {
    private var job: Job? = null

    override fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                runCatching { refresh() }
                delay(intervalMillis)
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
    }
}
