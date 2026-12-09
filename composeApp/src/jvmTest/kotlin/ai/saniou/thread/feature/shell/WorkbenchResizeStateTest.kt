package ai.saniou.thread.feature.shell

import ai.saniou.thread.feature.previewChrome
import ai.saniou.thread.feature.previewHomeState
import ai.saniou.thread.feature.home.WorkbenchHomePage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `app.multiWindow` is "state survives resize/split", not "a second window exists".
 *
 * The shell reclassifies the window live (`classifyThreadWindow`), so the risk is
 * that a resize silently resets navigation. These tests hold one [WorkbenchNavState]
 * across three width classes and assert it is never mutated by the reclassification
 * itself — only pane geometry follows the width.
 *
 * A second top-level window is deliberately *not* implemented: neither reference
 * client ships one (no `multi_window`/`window_manager` dependency in `CFluxDo` or
 * `lightdao`), and the persisted placement + pane geometry already give a restart
 * the same layout.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchResizeStateTest {

    @Test
    fun aLiveResizeKeepsTheRouteAndOnlyReclassifiesThePanes() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            var width by mutableStateOf(1280.dp)
            val thread = WorkbenchRoutes.thread("tieba", "1024")
            val initial = WorkbenchNavState(
                destination = WorkbenchDestination.Home,
                stacks = WorkbenchNavState.defaultStacks() +
                    (
                        WorkbenchDestination.Home to listOf(
                            WorkbenchRoutes.root(WorkbenchDestination.Home),
                            thread,
                        )
                        ),
                sourceId = "tieba",
            )
            var nav = initial

            setContent {
                Box(Modifier.size(width, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = { nav = reduceWorkbenchNav(nav, it, workbenchWidthClassOf(width)) },
                        strings = WorkbenchStrings.Default,
                        list = {},
                        reading = {},
                    )
                }
            }
            waitForIdle()
            onNodeWithTag("workbench-list-pane").assertExists()
            onNodeWithTag("workbench-reading-pane").assertExists()

            // Desktop → phone: the reading pane collapses into the pushed detail, but
            // the stack itself must be untouched.
            runOnUiThread { width = 390.dp }
            waitForIdle()
            assertEquals(thread, nav.topRoute, "resizing must not pop the stack")
            assertTrue(nav.canGoBack)
            // Phone projection: the pushed detail covers the list, it does not split it.
            onNodeWithTag("workbench-reading-pane").assertExists()
            onNodeWithTag("workbench-list-pane").assertDoesNotExist()
            onNodeWithTag("workbench-bottom-bar").assertExists()

            // Phone → studio: the same stack comes back, still on the thread.
            runOnUiThread { width = 1728.dp }
            waitForIdle()
            assertEquals(thread, nav.topRoute)
            assertEquals(2, nav.currentStack.size)
            onNodeWithTag("workbench-reading-pane").assertExists()
            onNodeWithTag("workbench-list-pane").assertExists()
            onNodeWithTag("workbench-bottom-bar").assertDoesNotExist()
        }

    @Test
    fun aResizeDoesNotResetTheSelectedSource() = runDesktopComposeUiTest(width = 1728, height = 1080) {
        var width by mutableStateOf(1728.dp)
        var nav = WorkbenchNavState(sourceId = "nmb")

        setContent {
            Box(Modifier.size(width, 1080.dp)) {
                WorkbenchShell(
                    state = nav,
                    chrome = previewChrome(nav),
                    onAction = { nav = reduceWorkbenchNav(nav, it, workbenchWidthClassOf(width)) },
                    strings = WorkbenchStrings.Default,
                    list = { WorkbenchHomePage(state = previewHomeState(), onContinue = {}) },
                    reading = {},
                )
            }
        }
        waitForIdle()

        runOnUiThread { width = 1024.dp }
        waitForIdle()

        assertEquals("nmb", nav.sourceId, "a width change must not fall back to the first source")
        assertEquals(WorkbenchDestination.Home, nav.destination)
    }
}

/** Mirrors the shell's own width classification for the test's reducer calls. */
private fun workbenchWidthClassOf(width: Dp) = ai.saniou.coreui.components.theme.threadWidthClass(width)
