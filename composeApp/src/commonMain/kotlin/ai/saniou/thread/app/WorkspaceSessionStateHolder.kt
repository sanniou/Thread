package ai.saniou.thread.app

import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Persisted workspace session plus the effective forum source selected in settings. */
data class WorkspaceSessionState(
    val session: WorkspaceSession? = null,
    /** Effective forum source id; null until settings load. */
    val forumSourceId: String? = null,
)

/**
 * Narrow collaborators of [WorkspaceSessionStateHolder]. The settings dependency is expressed as
 * a plain flow factory (not the generic, KType-based [ai.saniou.thread.domain.repository.SettingsRepository])
 * so tests never have to fake reflection.
 */
data class WorkspaceSessionDependencies(
    val sessions: WorkspaceSessionRepository,
    val observeForumSourceId: () -> Flow<String?>,
    /** Injectable clock so `updatedAtEpochMillis` assertions are deterministic. */
    val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
)

/**
 * Owns workspace-session restoration and the settings -> session forum-source sync that used to
 * live inline in `AppStateHolder`. Plain class: no Compose/Voyager, runs on the injected [scope].
 *
 * Behavior preserved from `AppStateHolder`:
 * - the initial state is `session == null` until the repository emits;
 * - a null forum source is mirrored into state but never written to the session;
 * - a destination change clears `lastContent` (the detail route is no longer restorable);
 * - a dropped restore reference is cleared only when it still matches the persisted one.
 */
class WorkspaceSessionStateHolder(
    private val dependencies: WorkspaceSessionDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(WorkspaceSessionState())
    val state: StateFlow<WorkspaceSessionState> = _state.asStateFlow()

    private var jobs: Job? = null

    /** Starts the session and forum-source collectors. Idempotent. */
    fun start() {
        if (jobs?.isActive == true) return
        jobs = scope.launch {
            launch { observeSession() }
            launch { observeForumSource() }
        }
    }

    fun stop() {
        jobs?.cancel()
        jobs = null
    }

    /** The user picked a destination: persist it and drop the detail route. */
    fun changeDestination(destination: WorkspaceDestination) {
        scope.launch {
            dependencies.sessions.update { current ->
                current.copy(
                    destination = destination,
                    lastContent = null,
                    updatedAtEpochMillis = dependencies.now(),
                )
            }
        }
    }

    /** The restored detail route is no longer valid; clear it when it still matches. */
    fun dropRestoredContent(reference: RestorableContentReference) {
        scope.launch {
            dependencies.sessions.update { current ->
                if (current.lastContent == reference) {
                    current.copy(lastContent = null, updatedAtEpochMillis = dependencies.now())
                } else {
                    current
                }
            }
        }
    }

    private suspend fun observeSession() {
        dependencies.sessions.observe().collect { session ->
            _state.update { it.copy(session = session) }
        }
    }

    private suspend fun observeForumSource() {
        dependencies.observeForumSourceId().collect { sourceId ->
            _state.update { it.copy(forumSourceId = sourceId) }
            if (sourceId == null) return@collect
            dependencies.sessions.update { current ->
                if (current.forumSourceId == sourceId) {
                    current
                } else {
                    current.copy(forumSourceId = sourceId, updatedAtEpochMillis = dependencies.now())
                }
            }
        }
    }
}
