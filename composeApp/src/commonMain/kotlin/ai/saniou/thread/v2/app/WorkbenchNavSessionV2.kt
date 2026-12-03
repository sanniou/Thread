package ai.saniou.thread.v2.app

import ai.saniou.thread.v2.shell.WorkbenchNavPersisterV2
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchNavTextStoreV2
import ai.saniou.thread.v2.shell.restoreWorkbenchNavV2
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
class WorkbenchNavSessionV2(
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
fun rememberWorkbenchNavSessionV2(
    store: WorkbenchNavTextStoreV2?,
    scope: CoroutineScope,
): WorkbenchNavSessionV2 {
    val persister = remember(store, scope) {
        store?.let { WorkbenchNavPersisterV2(scope = scope, store = it) }
    }
    DisposableEffect(persister) {
        onDispose { persister?.flush() }
    }
    val initialState = remember(store) {
        store?.restoreWorkbenchNavV2() ?: WorkbenchNavState()
    }
    val onNavChange = remember(persister) {
        persister?.let { writer -> { state: WorkbenchNavState -> writer.submit(state) } }
    }
    return remember(initialState, onNavChange) {
        WorkbenchNavSessionV2(initialState = initialState, onNavChange = onNavChange)
    }
}
