package ai.saniou.thread.feature.app

import ai.saniou.thread.feature.shell.WorkbenchNavPersister
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchNavTextStore
import ai.saniou.thread.feature.shell.restoreWorkbenchNav
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope

/**
 * The shell's navigation persistence for one app session.
 *
 * [initialState] is what the shell composes its first frame from — a restored
 * destination appears without a Home flash. [onNavChange] is the observation
 * point the shell host calls for every new nav state; a host without a store
 * (Android/iOS, previews, tests) gets null and nothing is persisted.
 */
@Immutable
class WorkbenchNavSession(
    val initialState: WorkbenchNavState,
    val onNavChange: ((WorkbenchNavState) -> Unit)?,
)

/**
 * Restores [store] once and wires its debounced writer into [scope].
 *
 * The flush on dispose is the quit path: a close inside the persist debounce
 * window still writes the last destination/stack/pane widths.
 */
@Composable
fun rememberWorkbenchNavSession(
    store: WorkbenchNavTextStore?,
    scope: CoroutineScope,
): WorkbenchNavSession {
    val persister = remember(store, scope) {
        store?.let { WorkbenchNavPersister(scope = scope, store = it) }
    }
    DisposableEffect(persister) {
        onDispose { persister?.flush() }
    }
    val initialState = remember(store) {
        store?.restoreWorkbenchNav() ?: WorkbenchNavState()
    }
    val onNavChange = remember(persister) {
        persister?.let { writer -> { state: WorkbenchNavState -> writer.submit(state) } }
    }
    return remember(initialState, onNavChange) {
        WorkbenchNavSession(initialState = initialState, onNavChange = onNavChange)
    }
}
