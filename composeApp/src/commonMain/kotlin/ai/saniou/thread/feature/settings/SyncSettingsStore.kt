package ai.saniou.thread.feature.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The single state owner of the Sync settings screen.
 *
 * The screen is split into several small holders (appearance, sources, transfer, blocks) that
 * each own one concern but share this store, so the UI still observes exactly one UiState.
 * Every write goes through [SyncSettingsReducer]; no holder mutates the state directly.
 */
class SyncSettingsStore(
    initialState: SyncSettingsUiState = SyncSettingsUiState(),
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<SyncSettingsUiState> = _state.asStateFlow()

    fun dispatch(action: SyncSettingsAction) {
        _state.update { SyncSettingsReducer.reduce(it, action) }
    }
}
