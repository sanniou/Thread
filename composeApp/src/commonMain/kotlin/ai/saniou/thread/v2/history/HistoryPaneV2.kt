package ai.saniou.thread.v2.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope

/**
 * History inside the Library destination: owns its store so switching Library
 * tabs keeps the loaded pages and the filter, exactly like the Saved tab.
 *
 * [refreshToken] is the shell's top route; it only changes when the destination
 * stack changes, which is the cue to re-read the first page (a thread opened from
 * a history row writes a fresh `accessTime` on return).
 */
@Composable
fun HistoryPaneV2(
    dependencies: HistoryDependenciesV2,
    refreshToken: Any? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) { HistoryStoreV2(dependencies, scope) }
    LaunchedEffect(store) { store.start() }
    LaunchedEffect(refreshToken) { store.refresh() }
    val state by store.state.collectAsState()
    HistoryPageV2(state = state, onEvent = store::dispatch)
}
