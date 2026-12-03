package ai.saniou.thread.v2

import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.coreui.v2.theme.threadWidthClassV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchPaneState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Shell geometry: one classification, four widths, no second spacing pass.
 * Assertions are on layout width and pane presence rather than screenshots so a
 * pane regression fails with a readable message.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchShellLayoutTest {

    @Test
    fun widthBreakpointsMatchTheSpecAtEveryBoundary() {
        assertEquals(ThreadWidthClassV2.Phone, threadWidthClassV2(0.dp))
        assertEquals(ThreadWidthClassV2.Phone, threadWidthClassV2(839.dp))
        assertEquals(ThreadWidthClassV2.Tablet, threadWidthClassV2(840.dp))
        assertEquals(ThreadWidthClassV2.Tablet, threadWidthClassV2(1279.dp))
        assertEquals(ThreadWidthClassV2.Desktop, threadWidthClassV2(1280.dp))
        assertEquals(ThreadWidthClassV2.Desktop, threadWidthClassV2(1679.dp))
        assertEquals(ThreadWidthClassV2.Studio, threadWidthClassV2(1680.dp))
    }

    @Test
    fun phoneUsesBottomBarAndSingleColumn() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { WorkbenchPreviewHost(width = 390.dp, height = 844.dp) }
        waitForIdle()

        onNodeWithTag("workbench-bottom-bar").assertExists()
        onNodeWithTag("workbench-rail").assertDoesNotExist()
        onNodeWithTag("workbench-list-pane").assertExists()
        onNodeWithTag("workbench-reading-pane").assertDoesNotExist()
        onNodeWithTag("workbench-splitter").assertDoesNotExist()
        onNodeWithTag("bottom-item-home").assertExists()
        onNodeWithTag("bottom-item-chat").assertExists()
    }

    @Test
    fun tabletUsesCollapsedRailAndTwoPanes() = runDesktopComposeUiTest(width = 1024, height = 768) {
        setContent { WorkbenchPreviewHost(width = 1024.dp, height = 768.dp) }
        waitForIdle()

        onNodeWithTag("workbench-rail").assertWidthIsEqualTo(68.dp)
        onNodeWithTag("workbench-rail").assertExists()
        onNodeWithTag("workbench-bottom-bar").assertDoesNotExist()
        onNodeWithTag("workbench-list-pane").assertExists()
        onNodeWithTag("workbench-reading-pane").assertExists()
        onNodeWithTag("workbench-splitter").assertExists()
        onNodeWithTag("workbench-source-column").assertDoesNotExist()
        // Collapsed rail keeps icons but not labels; the header still says 工作台.
        onNodeWithTag("rail-item-home").assertExists()
        onNodeWithText("资料库").assertDoesNotExist()
    }

    @Test
    fun desktopUses236RailAndThreePanes() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
        waitForIdle()

        onNodeWithTag("workbench-rail").assertWidthIsEqualTo(236.dp)
        onNodeWithText("资料库").assertExists()
        onNodeWithTag("workbench-list-pane").assertExists()
        onNodeWithTag("workbench-reading-pane").assertExists()
        onNodeWithTag("workbench-source-column").assertDoesNotExist()
        onNodeWithTag("workbench-status-pill").assertExists()
        onNodeWithTag("workbench-account-menu").assertExists()
        onNodeWithTag("workbench-source-switcher").assertExists()
    }

    @Test
    fun studioAddsTheSourceColumn() = runDesktopComposeUiTest(width = 1728, height = 1080) {
        setContent { WorkbenchPreviewHost(width = 1728.dp, height = 1080.dp) }
        waitForIdle()

        onNodeWithTag("workbench-source-column").assertExists()
        onNodeWithTag("workbench-rail").assertWidthIsEqualTo(236.dp)
        onNodeWithTag("workbench-list-pane").assertExists()
        onNodeWithTag("workbench-reading-pane").assertExists()
    }

    @Test
    fun phoneDetailPushesTheReadingPaneAndBackReturnsToList() =
        runDesktopComposeUiTest(width = 390, height = 844) {
            val thread = WorkbenchRoutes.thread("tieba", "1024")
            val initial = WorkbenchNavState(
                destination = WorkbenchDestination.Home,
                stacks = WorkbenchNavState.defaultStacks() +
                    (WorkbenchDestination.Home to listOf(
                        WorkbenchRoutes.root(WorkbenchDestination.Home),
                        thread,
                    )),
                sourceId = "tieba",
            )
            setContent {
                WorkbenchPreviewHost(
                    width = 390.dp,
                    height = 844.dp,
                    initialNavState = initial,
                )
            }
            waitForIdle()

            onNodeWithTag("workbench-reading-pane").assertExists()
            onNodeWithTag("workbench-list-pane").assertDoesNotExist()
            onNodeWithContentDescription("返回").performClick()
            waitForIdle()

            onNodeWithTag("workbench-list-pane").assertExists()
            onNodeWithTag("workbench-reading-pane").assertDoesNotExist()
        }

    @Test
    fun restoredPaneWidthAndVisibilityApplyOnTheFirstFrame() =
        runDesktopComposeUiTest(width = 1728, height = 1080) {
            // Exactly what a restored `desktop-nav-v2.json` produces: a per-class
            // splitter width plus a hidden source column.
            val panes = WorkbenchPaneState()
                .withListWidth(ThreadWidthClassV2.Studio, 480.dp)
                .copy(sourceColumnVisible = false)
            val initial = WorkbenchNavState(panes = panes, sourceId = "tieba")

            setContent {
                WorkbenchPreviewHost(
                    width = 1728.dp,
                    height = 1080.dp,
                    initialNavState = initial,
                )
            }
            waitForIdle()

            onNodeWithTag("workbench-source-column").assertDoesNotExist()
            onNodeWithTag("workbench-list-pane").assertWidthIsEqualTo(480.dp)
        }

    @Test
    fun ctrlKOpensThePaletteAndEscClosesIt() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
            waitForIdle()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.K) }
            }
            waitForIdle()
            onNodeWithTag("workbench-palette-overlay").assertExists()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag("workbench-palette-overlay").assertDoesNotExist()
        }

    @Test
    fun slashOpensScopedSearchAndEscClosesIt() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
            waitForIdle()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Slash) }
            waitForIdle()
            onNodeWithTag("workbench-search-overlay").assertExists()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag("workbench-search-overlay").assertDoesNotExist()
        }
}
