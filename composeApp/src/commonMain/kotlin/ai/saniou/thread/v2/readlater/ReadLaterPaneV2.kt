package ai.saniou.thread.v2.readlater

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope

/**
 * 稍后读 inside the Library destination.
 *
 * Owns its store like the History tab, so switching tabs keeps the loaded pages.
 * [refreshToken] is the shell's top route: a topic saved from another surface
 * writes a new row, and returning to this tab re-reads the first page.
 */
@Composable
fun ReadLaterPaneV2(
    dependencies: ReadLaterDependenciesV2,
    refreshToken: Any? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) { ReadLaterStoreV2(dependencies, scope) }
    LaunchedEffect(store) { store.start() }
    LaunchedEffect(refreshToken) { store.refresh() }
    val state by store.state.collectAsState()
    ReadLaterPageV2(state = state, onEvent = store::dispatch)
}
