package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShell
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 外观 ▸ 导航布局/导航顺序 are consumed by the real shell, not only by the settings rows:
 * a forced BOTTOM_BAR wins over the window class, a forced RAIL wins over the compact
 * class, and the persisted order reorders the rendered destinations.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadShellNavigationPreferencesTest {

    @Test
    fun orderedPrimaryKeepsKnownIdsAndAppendsTheRest() {
        val ordered = ThreadDestination.orderedPrimary(listOf("feed", "home", "retired", "feed"))
        assertEquals(
            listOf(
                ThreadDestination.Feed,
                ThreadDestination.Home,
                ThreadDestination.Channels,
                ThreadDestination.Library,
                ThreadDestination.Inbox,
            ),
            ordered,
        )
        assertEquals(
            ThreadDestination.primaryShortcutDestinations,
            ThreadDestination.orderedPrimary(emptyList()),
        )
    }

    @Test
    fun forcedBottomBarOverridesTheWideWindowClass() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadShell(
                    destination = ThreadDestination.Home,
                    onDestinationChange = {},
                    navLayout = NavigationLayout.BOTTOM_BAR,
                ) { Text("page") }
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.BottomBar).assertExists()
        onNodeWithTag(ThreadShellTestTags.Rail).assertDoesNotExist()
    }

    @Test
    fun forcedRailOverridesTheCompactWindowClass() = runDesktopComposeUiTest(width = 600, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadShell(
                    destination = ThreadDestination.Home,
                    onDestinationChange = {},
                    navLayout = NavigationLayout.RAIL,
                ) { Text("page") }
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.Rail).assertExists()
        onNodeWithTag(ThreadShellTestTags.BottomBar).assertDoesNotExist()
    }
}
