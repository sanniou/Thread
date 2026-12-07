package ai.saniou.thread.v2.perf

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
const val PerfOverlayEnabledKeyV2: String = "perf_overlay_enabled_v1"

/**
 * Shell diagnostics switches.
 *
 * Today that is exactly one switch, and it is persisted: a frame monitor you have
 * to re-enable on every launch is a monitor nobody uses.
 */
@Immutable
data class ShellDiagnosticsStateV2(
    val perfOverlayEnabled: Boolean = false,
    val loaded: Boolean = false,
)

sealed interface ShellDiagnosticsEventV2 {
    data class Loaded(val perfOverlayEnabled: Boolean) : ShellDiagnosticsEventV2
    data object TogglePerfOverlay : ShellDiagnosticsEventV2
}

@Immutable
data class ShellDiagnosticsReductionV2(
    val state: ShellDiagnosticsStateV2,
    /** Non-null when the switch changed and has to be written back. */
    val persistPerfOverlay: Boolean? = null,
)

/**
 * Pure diagnostics reducer.
 *
 * `Loaded` is applied once, so a slow settings read cannot flip the overlay off
 * again after the user turned it on.
 */
object ShellDiagnosticsReducerV2 {
    fun reduce(
        state: ShellDiagnosticsStateV2,
        event: ShellDiagnosticsEventV2,
    ): ShellDiagnosticsReductionV2 = when (event) {
        is ShellDiagnosticsEventV2.Loaded ->
            if (state.loaded) {
                ShellDiagnosticsReductionV2(state)
            } else {
                ShellDiagnosticsReductionV2(
                    state.copy(perfOverlayEnabled = event.perfOverlayEnabled, loaded = true),
                )
            }

        ShellDiagnosticsEventV2.TogglePerfOverlay -> {
            val next = !state.perfOverlayEnabled
            ShellDiagnosticsReductionV2(
                state = state.copy(perfOverlayEnabled = next, loaded = true),
                persistPerfOverlay = next,
            )
        }
    }
}

/** Holds [ShellDiagnosticsStateV2] and writes the one switch back to settings. */
class ShellDiagnosticsStoreV2(
    private val settings: SettingsRepository?,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(ShellDiagnosticsStateV2())
    val state: StateFlow<ShellDiagnosticsStateV2> = mutableState.asStateFlow()

    fun start() {
        val repository = settings ?: run {
            mutableState.value = mutableState.value.copy(loaded = true)
            return
        }
        scope.launch {
            val stored = runCatching {
                repository.getValue<Boolean>(PerfOverlayEnabledKeyV2)
            }.getOrNull() ?: false
            dispatch(ShellDiagnosticsEventV2.Loaded(stored))
        }
    }

    fun togglePerfOverlay() = dispatch(ShellDiagnosticsEventV2.TogglePerfOverlay)

    fun dispatch(event: ShellDiagnosticsEventV2) {
        val reduction = ShellDiagnosticsReducerV2.reduce(mutableState.value, event)
        mutableState.value = reduction.state
        val persist = reduction.persistPerfOverlay ?: return
        val repository = settings ?: return
        scope.launch {
            runCatching { repository.saveValue(PerfOverlayEnabledKeyV2, persist) }
        }
    }
}
