package ai.saniou.thread.feature.perf

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Settings key: whether the frame-time overlay is mounted. */
const val PerfOverlayEnabledKey: String = "perf_overlay_enabled_v1"

/**
 * Shell diagnostics switches.
 *
 * Today that is exactly one switch, and it is persisted: a frame monitor you have
 * to re-enable on every launch is a monitor nobody uses.
 */
@Immutable
data class ShellDiagnosticsState(
    val perfOverlayEnabled: Boolean = false,
    val loaded: Boolean = false,
)

sealed interface ShellDiagnosticsEvent {
    data class Loaded(val perfOverlayEnabled: Boolean) : ShellDiagnosticsEvent
    data object TogglePerfOverlay : ShellDiagnosticsEvent
}

@Immutable
data class ShellDiagnosticsReduction(
    val state: ShellDiagnosticsState,
    /** Non-null when the switch changed and has to be written back. */
    val persistPerfOverlay: Boolean? = null,
)

/**
 * Pure diagnostics reducer.
 *
 * `Loaded` is applied once, so a slow settings read cannot flip the overlay off
 * again after the user turned it on.
 */
object ShellDiagnosticsReducer {
    fun reduce(
        state: ShellDiagnosticsState,
        event: ShellDiagnosticsEvent,
    ): ShellDiagnosticsReduction = when (event) {
        is ShellDiagnosticsEvent.Loaded ->
            if (state.loaded) {
                ShellDiagnosticsReduction(state)
            } else {
                ShellDiagnosticsReduction(
                    state.copy(perfOverlayEnabled = event.perfOverlayEnabled, loaded = true),
                )
            }

        ShellDiagnosticsEvent.TogglePerfOverlay -> {
            val next = !state.perfOverlayEnabled
            ShellDiagnosticsReduction(
                state = state.copy(perfOverlayEnabled = next, loaded = true),
                persistPerfOverlay = next,
            )
        }
    }
}

/** Holds [ShellDiagnosticsState] and writes the one switch back to settings. */
class ShellDiagnosticsStore(
    private val settings: SettingsRepository?,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(ShellDiagnosticsState())
    val state: StateFlow<ShellDiagnosticsState> = mutableState.asStateFlow()

    fun start() {
        val repository = settings ?: run {
            mutableState.value = mutableState.value.copy(loaded = true)
            return
        }
        scope.launch {
            val stored = runCatching {
                repository.getValue<Boolean>(PerfOverlayEnabledKey)
            }.getOrNull() ?: false
            dispatch(ShellDiagnosticsEvent.Loaded(stored))
        }
    }

    fun togglePerfOverlay() = dispatch(ShellDiagnosticsEvent.TogglePerfOverlay)

    fun dispatch(event: ShellDiagnosticsEvent) {
        val reduction = ShellDiagnosticsReducer.reduce(mutableState.value, event)
        mutableState.value = reduction.state
        val persist = reduction.persistPerfOverlay ?: return
        val repository = settings ?: return
        scope.launch {
            runCatching { repository.saveValue(PerfOverlayEnabledKey, persist) }
        }
    }
}
