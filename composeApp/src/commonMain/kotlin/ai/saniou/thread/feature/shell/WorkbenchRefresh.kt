package ai.saniou.thread.feature.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * One refresh request, broadcast to whatever page is currently mounted.
 *
 * The shell's `F5` / `Ctrl+R` used to call a single host callback, which could only
 * ever refresh Home: pressing refresh while reading a thread silently reloaded a
 * page the reader was not looking at. The shell now increments [tick]; each page
 * store subscribes through [LocalWorkbenchRefresh] and reloads *itself*, so the
 * chord means "refresh what I am looking at" on every destination.
 *
 * A page that cannot refresh simply ignores the tick; the sidebar/home refresh
 * button keeps its direct callback because it names its target.
 */
class WorkbenchRefresh {
    var tick by mutableStateOf(0)
        private set

    fun request() {
        tick += 1
    }
}

/**
 * Provided once by [WorkbenchShell] above the page slots. The default instance is
 * shared and never incremented, which keeps previews and standalone smoke tests
 * free of a refresh dependency.
 */
val LocalWorkbenchRefresh = staticCompositionLocalOf { WorkbenchRefresh() }

/**
 * Runs [onRefresh] whenever a new shell refresh request arrives, never on first
 * composition. Pages key this on their store so a recreated store does not replay
 * a request it has already handled.
 */
@androidx.compose.runtime.Composable
fun WorkbenchRefreshEffect(key: Any?, onRefresh: () -> Unit) {
    val bus = LocalWorkbenchRefresh.current
    androidx.compose.runtime.LaunchedEffect(bus, key) {
        // Skip the value that was already there when this page mounted: only ticks
        // that happen while the page is on screen may reload it.
        var seen = bus.tick
        androidx.compose.runtime.snapshotFlow { bus.tick }.collect { tick ->
            if (tick != seen) {
                seen = tick
                onRefresh()
            }
        }
    }
}
