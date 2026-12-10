package ai.saniou.thread.app

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.NotificationCategory
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.settings.NotificationDelivery
import ai.saniou.thread.domain.model.settings.NotificationPreferenceCategory
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.model.settings.notificationPreferenceCategoryOf
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOf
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
    /**
     * Server-notification loop owned by the shell. The legacy shell leaves it null (it
     * never started the loop); the composition root passes its one sync instance so the
     * coordinator remains the only starter.
     */
    val notificationSync: NotificationInboxSync? = null,
    /**
     * Wait window that folds a burst of inbox emissions (one sync pass writes rows
     * one at a time) into one delta + one notification. 0 keeps the legacy
     * immediate behavior.
     */
    val notificationCoalesceMillis: Long = 0L,
    /**
     * Per-category switches + delivery choice. The default keeps the legacy behavior
     * (all categories, OS surface); a graph without a preferences store therefore
     * does not silently stop notifying.
     */
    val notificationPreferences: () -> Flow<NotificationPreferences> = {
        flowOf(NotificationPreferences.Default)
    },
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
 * - `start()` starts the reader scheduler, the optional server-notification loop, and either the
 *   platform bridge or the fixed-interval one;
 * - the inbox notification only fires when a service exists and reports itself available, on the
 *   first unread increase, and the copy differs for a single vs. multiple new notifications; a
 *   failed or throwing notify never kills the collector;
 * - `stop()` tears down the bridge, the notification loop, the scheduler and the collector.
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
        dependencies.notificationSync?.start()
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
        dependencies.notificationSync?.stop()
        dependencies.readerScheduler.stop()
        notificationsJob?.cancel()
        notificationsJob = null
    }

    private suspend fun observeInboxNotifications() {
        val service = dependencies.notificationService ?: return
        var lastUnread = -1
        var lastByKind: Map<InboxKind, Int> = emptyMap()
        val summaries = dependencies.observeInboxSummary()
        val coalesced = if (dependencies.notificationCoalesceMillis > 0L) {
            summaries.debounce(dependencies.notificationCoalesceMillis)
        } else {
            summaries
        }
        combine(coalesced, dependencies.notificationPreferences()) { summary, preferences ->
            summary to preferences
        }.collect { (summary, preferences) ->
            if (lastUnread >= 0 && summary.unread > lastUnread) {
                val delta = summary.unread - lastUnread
                val increasedKinds = summary.unreadByKind.keys.filter { kind ->
                    (summary.unreadByKind[kind] ?: 0) > (lastByKind[kind] ?: 0)
                }
                val categories = increasedKinds.map(::notificationPreferenceCategoryOf)
                // An aggregate-only summary has no kind data; delivery still gates it.
                val category = categories.firstOrNull { preferences.isCategoryEnabled(it) }
                val anyAllowed = categories.isEmpty() || category != null
                if (anyAllowed && preferences.delivery == NotificationDelivery.SYSTEM_NOTIFICATION) {
                    notifyInbox(service, delta, category)
                }
            }
            lastUnread = summary.unread
            lastByKind = summary.unreadByKind
        }
    }

    /**
     * A missing tray/notification permission is reported by [SystemNotificationService.isAvailable];
     * a service that throws must not take the collector down with it. Both cases are silent —
     * there is nothing truthful to show when the OS surface is unavailable.
     */
    private suspend fun notifyInbox(
        service: SystemNotificationService,
        delta: Int,
        preferenceCategory: NotificationPreferenceCategory?,
    ) {
        val available = runCatching { service.isAvailable() }.getOrDefault(false)
        if (!available) return
        try {
            service.notify(
                title = dependencies.notificationTexts.resolve(ShellNotificationText.InboxTitle),
                body = if (delta == 1) {
                    dependencies.notificationTexts.resolve(ShellNotificationText.SingleUnread)
                } else {
                    dependencies.notificationTexts.resolve(ShellNotificationText.MultipleUnread(delta))
                },
                deepLink = INBOX_DEEP_LINK,
                notificationId = INBOX_NOTIFICATION_ID,
                // The kind decides the OS channel; an aggregate-only delta stays Inbox.
                category = osCategory(preferenceCategory),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // A tray that rejects or throws is an unavailable surface, not a crash.
        }
    }

    private companion object {
        const val INBOX_DEEP_LINK = "thread://inbox"

        /** Stable id: a newer unread bump replaces the previous inbox notification. */
        const val INBOX_NOTIFICATION_ID = "inbox-unread"

        /** Preference kind → the OS channel the platform maps to its own surface. */
        fun osCategory(category: NotificationPreferenceCategory?): NotificationCategory = when (category) {
            NotificationPreferenceCategory.DIRECT_MESSAGE -> NotificationCategory.Chat
            NotificationPreferenceCategory.SYSTEM -> NotificationCategory.System
            else -> NotificationCategory.Inbox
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
