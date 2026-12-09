package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.ThreadWidthClass
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.WorkbenchShell
import ai.saniou.thread.feature.shell.WorkbenchStrings
import ai.saniou.thread.feature.shell.reduceWorkbenchNav
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * Phone projection is a filmstrip (spec §4.4): the detail pane slides in over the
 * list. With the test clock frozen both panes are composed mid-slide; after the
 * 220ms token the list is gone. A plain `when` swap fails the first assertion, so
 * this test pins the transition, not just the end state.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchFilmstripTest {

    @Test
    fun openingADetailKeepsBothPanesComposedUntilTheSlideEnds() =
        runDesktopComposeUiTest(width = 390, height = 844) {
            mainClock.autoAdvance = false
            var nav by mutableStateOf(WorkbenchNavState())
            setContent {
                TestTheme(width = 390.dp, height = 844.dp) {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        WorkbenchShell(
                            state = nav,
                            chrome = previewChrome(nav, WorkbenchStrings.Default),
                            onAction = { action ->
                                nav = reduceWorkbenchNav(nav, action, ThreadWidthClass.Phone)
                            },
                            list = {},
                            reading = {},
                            strings = WorkbenchStrings.Default,
                        )
                    }
                }
            }
            mainClock.advanceTimeBy(1_000)
            onNodeWithTag("workbench-list-pane").assertExists()

            runOnIdle {
                nav = reduceWorkbenchNav(
                    nav,
                    WorkbenchAction.OpenRoute(WorkbenchRoutes.settings),
                    ThreadWidthClass.Phone,
                )
            }
            mainClock.advanceTimeByFrame()

            // Mid-transition: the list is still painted under the incoming detail.
            onNodeWithTag("workbench-list-pane").assertExists()
            onNodeWithTag("workbench-reading-pane").assertExists()

            mainClock.advanceTimeBy(600)
            onNodeWithTag("workbench-list-pane").assertDoesNotExist()
            onNodeWithTag("workbench-reading-pane").assertExists()
        }
}
