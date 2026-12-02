package ai.saniou.thread.app

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Read-only shell surfaces mirrored from the domain: appearance preferences and activity center. */
data class ShellAmbientState(
    val appearance: AppearancePreferences = AppearancePreferences(),
    val activity: ActivityCenterSnapshot = ActivityCenterSnapshot(),
)

/**
 * Narrow collaborators of [ShellAmbientStateHolder]. Both are plain flow factories so tests can
 * drive them with a `MutableStateFlow`; passing the use cases would be wider with no benefit.
 */
data class ShellAmbientDependencies(
    val observeAppearance: () -> Flow<AppearancePreferences>,
    val observeActivity: () -> Flow<ActivityCenterSnapshot>,
)

/**
 * Owns the two passive shell surfaces the UI renders but never mutates: appearance preferences and
 * the activity-center snapshot. Plain class: no Compose/Voyager, runs on the injected [scope].
 *
 * Behavior preserved from `AppStateHolder`: each domain flow is mirrored into state; the defaults
 * (`AppearancePreferences()` / `ActivityCenterSnapshot()`) are used until the first emission.
 */
class ShellAmbientStateHolder(
    private val dependencies: ShellAmbientDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ShellAmbientState())
    val state: StateFlow<ShellAmbientState> = _state.asStateFlow()

    private var jobs: Job? = null

    /** Starts the appearance and activity collectors. Idempotent. */
    fun start() {
        if (jobs?.isActive == true) return
        jobs = scope.launch {
            launch { observeAppearance() }
            launch { observeActivity() }
        }
    }

    fun stop() {
        jobs?.cancel()
        jobs = null
    }

    private suspend fun observeAppearance() {
        dependencies.observeAppearance().collect { preferences ->
            _state.update { it.copy(appearance = preferences) }
        }
    }

    private suspend fun observeActivity() {
        dependencies.observeActivity().collect { snapshot ->
            _state.update { it.copy(activity = snapshot) }
        }
    }
}
