package ai.saniou.thread.v2.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `F5` / `Ctrl+R` must refresh what the reader is looking at.
 *
 * The shell used to take a single host callback, which could only refresh Home: the
 * chord reloaded a page that was not on screen while the visible one stayed stale.
 * The bus is the contract between the shell and the mounted pages, so its two
 * non-obvious rules are pinned here: first composition never fires a refresh, and a
 * page that mounts after a request does not consume a past one.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchRefreshV2Test {

    @Test
    fun aRequestReachesEveryMountedPage() = runComposeUiTest {
        val bus = WorkbenchRefreshV2()
        var first = 0
        var second = 0
        setContent {
            Host(bus) {
                WorkbenchRefreshEffectV2(Unit) { first += 1 }
                WorkbenchRefreshEffectV2(Unit) { second += 1 }
            }
        }
        waitForIdle()
        assertEquals(0, first)
        assertEquals(0, second)

        runOnUiThread { bus.request() }
        waitForIdle()

        assertEquals(1, first)
        assertEquals(1, second)
    }

    @Test
    fun mountingAfterARequestDoesNotReplayIt() = runComposeUiTest {
        val bus = WorkbenchRefreshV2()
        var late = 0
        var mounted by mutableStateOf(false)
        setContent {
            Host(bus) {
                if (mounted) {
                    WorkbenchRefreshEffectV2(Unit) { late += 1 }
                }
            }
        }
        waitForIdle()

        runOnUiThread { bus.request() }
        waitForIdle()
        runOnUiThread { mounted = true }
        waitForIdle()

        // A page that appears after the request has nothing stale to reload.
        assertEquals(0, late)

        runOnUiThread { bus.request() }
        waitForIdle()
        assertEquals(1, late)
    }

    @Composable
    private fun Host(bus: WorkbenchRefreshV2, content: @Composable () -> Unit) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalWorkbenchRefreshV2 provides bus,
        ) {
            content()
        }
    }
}
