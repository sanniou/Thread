package ai.saniou.thread.feature.shell

import ai.saniou.thread.feature.WorkbenchPreviewHost
import ai.saniou.thread.feature.previewChrome
import ai.saniou.thread.feature.previewNavState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The ⋯ menu's 帧诊断 entry is host-installed: a shell without a diagnostics store
 * must not render a control that toggles nothing, and a shell with one must call
 * back exactly once per click.
 *
 * The entry is the only way to reach the frame monitor, so "the item is missing"
 * is the difference between a dead switch and an absent feature.
 */
@OptIn(ExperimentalTestApi::class)
class ShellDiagnosticsMenuTest {

    @Test
    fun aShellWithoutADiagnosticsStoreRendersNoPerfEntry() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
            waitForIdle()

            onNodeWithTag("workbench-overflow-menu").performClick()
            waitForIdle()

            onNodeWithText("开启帧诊断").assertDoesNotExist()
            onNodeWithText("关闭帧诊断").assertDoesNotExist()
        }

    @Test
    fun theEntrySaysOpenWhenTheOverlayIsOffAndClosesWhenItIsOn() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            // Real state, not a plain var: the menu label has to recompose.
            var enabled by mutableStateOf(false)
            var toggles = 0
            val nav = previewNavState()
            setContent {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = {},
                        strings = WorkbenchStrings.Default,
                        list = {},
                        reading = {},
                        diagnostics = ShellDiagnosticsMenu(
                            enabled = enabled,
                            onToggle = {
                                toggles += 1
                                enabled = !enabled
                            },
                        ),
                    )
                }
            }
            waitForIdle()

            onNodeWithTag("workbench-overflow-menu").performClick()
            waitForIdle()
            onNodeWithText("开启帧诊断").assertExists()

            onNodeWithText("开启帧诊断").performClick()
            waitForIdle()

            assertEquals(1, toggles)
            assertTrue(enabled, "the item must drive the host's switch, not just close")

            onNodeWithTag("workbench-overflow-menu").performClick()
            waitForIdle()
            onNodeWithText("关闭帧诊断").assertExists()
        }
}
