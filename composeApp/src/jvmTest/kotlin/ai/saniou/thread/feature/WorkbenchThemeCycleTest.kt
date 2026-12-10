package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ⌘T in the preview tree really cycles the palette instead of being swallowed.
 *
 * The preview host owns its own theme state, so this proves the whole path: the registry
 * resolves ⌘T to [WorkbenchShortcutId.ThemeCycle], the shell's key handler calls the host
 * callback, and the host repaints. A chord that resolves but paints nothing would pass a
 * table-only test and still be a dead key.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchThemeCycleTest {

    @Test
    fun commandTIsTheThemeCycleInTheRegistry() {
        assertEquals(
            WorkbenchShortcutId.ThemeCycle,
            WorkbenchShortcuts.resolve(
                key = Key.T,
                command = true,
                shift = false,
                alt = false,
            )?.id,
        )
    }

    @Test
    fun commandTWrapsTheThreePreviewPalettes() = runDesktopComposeUiTest(1280, 800) {
        setContent {
            // The preview host starts in Paper and cycles Paper → Graphite → AMOLED.
            WorkbenchPreviewHost(width = 1280.dp, height = 800.dp, mode = ThreadThemeMode.Paper)
        }
        waitForIdle()

        // Three presses return to Paper, so the cycle is closed rather than one-way. The
        // observable proof is the shell's own background, captured before and after.
        onNodeWithTag("workbench-shell").requestFocus()
        val start = onNodeWithTag("workbench-shell").captureToImage().toPixelMap()
        val startPixel = start[4, 4]

        repeat(3) {
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.T) }
            }
            waitForIdle()
        }
        val wrapped = onNodeWithTag("workbench-shell").captureToImage().toPixelMap()
        assertEquals(startPixel, wrapped[4, 4], "three ⌘T presses must return to the first palette")

        // And one press really changes it: the cycle is not a no-op.
        onNodeWithTag("workbench-shell").performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.T) }
        }
        waitForIdle()
        val stepped = onNodeWithTag("workbench-shell").captureToImage().toPixelMap()
        assertTrue(stepped[4, 4] != startPixel, "⌘T did not repaint the shell")
    }
}
