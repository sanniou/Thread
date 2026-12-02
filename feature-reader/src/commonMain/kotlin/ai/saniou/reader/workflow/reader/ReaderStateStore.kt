package ai.saniou.reader.workflow.reader

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Single source of truth for [ReaderUiState].
 *
 * The three reader holders share one store so the screen still exposes exactly one state
 * object. State is only replaced through [ReaderReducer].
 */
public class ReaderStateStore(initial: ReaderUiState = ReaderUiState()) {

    private val _state = MutableStateFlow(initial)
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    fun dispatch(action: ReaderAction) {
        _state.update { ReaderReducer.reduce(it, action) }
    }
}
