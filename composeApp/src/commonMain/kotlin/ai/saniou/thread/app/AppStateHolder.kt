package ai.saniou.thread.app

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Immutable view of everything the shell needs before, during and around the
 * navigator.
 */
data class AppShellState(
    val session: WorkspaceSession? = null,
    /** Effective forum source selected in settings; null until settings load. */
    val forumSourceId: String? = null,
    val appearance: AppearancePreferences = AppearancePreferences(),
    val activity: ActivityCenterSnapshot = ActivityCenterSnapshot(),
    val challenge: UiChallengeHandler.ChallengeRequest? = null,
)

/** Everything the shell can ask the state holder to do. */
sealed interface AppShellEvent {
    /** The user picked a workspace destination; persisted for session restore. */
    data class DestinationChanged(val destination: WorkspaceDestination) : AppShellEvent

    /** The persisted detail route is no longer restorable, so it must be dropped. */
    data class RestoredContentDropped(val reference: RestorableContentReference) : AppShellEvent

    data object DismissChallenge : AppShellEvent

    data class CompleteChallenge(val cookies: String) : AppShellEvent
}

/**
 * Thin facade over the focused shell state holders. It owns no orchestration of its own: it
 * combines their state flows into the single [AppShellState] the composition renders, forwards
 * [start]/[stop] to each holder, and routes shell events to the holder that owns the concern.
 *
 * The orchestration lives in:
 * - [WorkspaceSessionStateHolder] — session restore + settings -> session forum-source sync;
 * - [ChallengeStateHolder] — verification surface complete/dismiss;
 * - [ShellAmbientStateHolder] — appearance + activity snapshots;
 * - [ShellBootstrapCoordinator] — refresh schedule/bridge + inbox notification bootstrap.
 *
 * The facade stays framework-free: a plain class driving a [StateFlow], started and stopped by the
 * composition. Navigation itself stays in the shell because Voyager's navigator is a
 * composition-scoped object.
 */
class AppStateHolder(
    private val sessionHolder: WorkspaceSessionStateHolder,
    private val challengeHolder: ChallengeStateHolder,
    private val ambientHolder: ShellAmbientStateHolder,
    private val bootstrapCoordinator: ShellBootstrapCoordinator,
    scope: CoroutineScope,
) {
    val state: StateFlow<AppShellState> = combine(
        sessionHolder.state,
        challengeHolder.state,
        ambientHolder.state,
    ) { session, challenge, ambient ->
        AppShellState(
            session = session.session,
            forumSourceId = session.forumSourceId,
            appearance = ambient.appearance,
            activity = ambient.activity,
            challenge = challenge,
        )
    }.stateIn(scope, SharingStarted.Eagerly, AppShellState())

    /** Starts the refresh schedule, notification bootstrap and long-lived collectors. Idempotent per holder. */
    fun start() {
        sessionHolder.start()
        challengeHolder.start()
        ambientHolder.start()
        bootstrapCoordinator.start()
    }

    fun stop() {
        bootstrapCoordinator.stop()
        ambientHolder.stop()
        challengeHolder.stop()
        sessionHolder.stop()
    }

    fun handle(event: AppShellEvent) {
        when (event) {
            is AppShellEvent.DestinationChanged -> sessionHolder.changeDestination(event.destination)
            is AppShellEvent.RestoredContentDropped -> sessionHolder.dropRestoredContent(event.reference)
            AppShellEvent.DismissChallenge -> challengeHolder.dismiss()
            is AppShellEvent.CompleteChallenge -> challengeHolder.complete(event.cookies)
        }
    }
}
