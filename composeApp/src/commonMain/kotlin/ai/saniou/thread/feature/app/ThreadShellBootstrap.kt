package ai.saniou.thread.feature.app

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_543fab9d19
import thread.composeapp.generated.resources.s_abe10f8a12
import thread.composeapp.generated.resources.s_cd0aecbcd0

/**
 * One sync pass writes inbox rows one at a time; the coordinator folds that burst into a
 * single notification carrying the total delta. The value is production wiring, so a
 * test that builds the same dependencies is gating at the same window the app uses.
 */
internal const val NOTIFICATION_COALESCE_MILLIS = 1_000L

/**
 * Production wiring of the shell's background coordinator.
 *
 * This is the *only* place the app builds [ShellBootstrapDependencies]: [rememberShellBootstrapCoordinator]
 * passes the real repositories here, and the gating tests build the same object through
 * this function, so the gate they assert is the gate the app runs.
 *
 * [inboxSummary] and [notificationPreferences] stay lambdas (not the repositories
 * themselves) so a caller can supply the production read without faking the whole inbox
 * store, while the notification loop still reads whatever the app reads.
 */
internal fun shellBootstrapDependencies(
    readerScheduler: ReaderRefreshScheduler,
    notificationSync: NotificationInboxSync?,
    inboxSummary: () -> Flow<InboxSummary>,
    notificationPreferences: () -> Flow<NotificationPreferences>,
    notificationService: SystemNotificationService?,
    backgroundRefreshBridge: BackgroundRefreshBridge?,
    fallbackRefresh: suspend () -> Unit,
    notificationTexts: ShellNotificationTextResolver,
): ShellBootstrapDependencies = ShellBootstrapDependencies(
    readerScheduler = readerScheduler,
    backgroundRefreshBridge = backgroundRefreshBridge,
    fallbackRefresh = fallbackRefresh,
    observeInboxSummary = inboxSummary,
    notificationService = notificationService,
    notificationTexts = notificationTexts,
    notificationSync = notificationSync,
    notificationCoalesceMillis = NOTIFICATION_COALESCE_MILLIS,
    notificationPreferences = notificationPreferences,
)

/**
 * The app's one background coordinator over the real graph: reader schedule, the
 * server-notification loop, the platform bridge (or the fixed-interval fallback), and the
 * inbox notification collector gated by the persisted [NotificationPreferences].
 *
 * The caller owns the lifecycle: `ThreadApp` starts/stops the instance it creates, and a
 * host that opens several windows over one process (desktop ⌘T) hoists one instance and
 * starts it once, so two windows cannot run two refresh loops over the same repositories.
 *
 * A graph without a preferences binding keeps the legacy behavior (all categories, OS
 * surface) instead of silently muting the user; a graph without a notification service
 * still starts the refresh schedule and simply has no OS surface to paint on.
 */
@Composable
internal fun rememberShellBootstrapCoordinator(
    repositories: ThreadRepositories,
    systemNotificationService: SystemNotificationService?,
    backgroundRefreshBridge: BackgroundRefreshBridge?,
    scope: CoroutineScope,
): ShellBootstrapCoordinator {
    val refreshCycle = remember(repositories) {
        ThreadBackgroundRefreshCycle(
            readerScheduler = repositories.readerScheduler,
            notificationSync = repositories.notificationSync,
            refreshTiebaInbox = repositories.tiebaInboxSync?.let { sync ->
                { sync.refresh(maxPages = 1) }
            },
        )
    }
    return remember(
        repositories,
        refreshCycle,
        systemNotificationService,
        backgroundRefreshBridge,
        scope,
    ) {
        ShellBootstrapCoordinator(
            dependencies = shellBootstrapDependencies(
                readerScheduler = repositories.readerScheduler,
                notificationSync = repositories.notificationSync,
                inboxSummary = { repositories.inboxRepository.observeSummary() },
                notificationPreferences = {
                    repositories.notificationPreferencesRepository?.observe()
                        ?: flowOf(NotificationPreferences.Default)
                },
                notificationService = systemNotificationService,
                backgroundRefreshBridge = backgroundRefreshBridge,
                fallbackRefresh = { refreshCycle.refreshOnce() },
                notificationTexts = inboxNotificationTexts(),
            ),
            scope = scope,
        )
    }
}

/** The inbox notification copy, resolved from the app's one resource bundle. */
internal fun inboxNotificationTexts(): ShellNotificationTextResolver =
    ShellNotificationTextResolver { text ->
        when (text) {
            ShellNotificationText.InboxTitle -> getString(Res.string.s_cd0aecbcd0)
            ShellNotificationText.SingleUnread -> getString(Res.string.s_543fab9d19)
            is ShellNotificationText.MultipleUnread ->
                getString(Res.string.s_abe10f8a12, text.delta)
        }
    }
