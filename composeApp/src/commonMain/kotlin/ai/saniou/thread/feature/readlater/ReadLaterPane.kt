package ai.saniou.thread.feature.readlater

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
fun ReadLaterPane(
    dependencies: ReadLaterDependencies,
    refreshToken: Any? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) { ReadLaterStore(dependencies, scope) }
    LaunchedEffect(store) { store.start() }
    LaunchedEffect(refreshToken) { store.refresh() }
    val state by store.state.collectAsState()
    ReadLaterPage(state = state, onEvent = store::dispatch)
}
