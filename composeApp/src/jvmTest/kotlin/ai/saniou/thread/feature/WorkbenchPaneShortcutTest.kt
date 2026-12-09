package ai.saniou.thread.feature

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * `Alt+1` / `Alt+2` are real pane switches, not help-sheet decoration: on desktop
 * geometry the reading pane and its splitter disappear and come back, and the
 * reducer state is what drives the layout (no local visibility flag).
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchPaneShortcutTest {

    @Test
    fun altOneCollapsesAndAltTwoRestoresTheReadingPane() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
            waitForIdle()
            onNodeWithTag("workbench-reading-pane").assertExists()
            onNodeWithTag("workbench-splitter").assertExists()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.One) }
            }
            waitForIdle()
            onNodeWithTag("workbench-reading-pane").assertDoesNotExist()
            onNodeWithTag("workbench-splitter").assertDoesNotExist()
            onNodeWithTag("workbench-list-pane").assertExists()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.Two) }
            }
            waitForIdle()
            onNodeWithTag("workbench-reading-pane").assertExists()
            onNodeWithTag("workbench-splitter").assertExists()
        }
}
