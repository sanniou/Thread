package ai.saniou.thread.ui.shell

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test

/**
 * The rail badge is fed by real aggregates only: the 版块 count is the sum of the channels'
 * cached unread topics, an empty map paints nothing, and a large sum is clamped to `99+`
 * exactly where the rail paints it.
 */
@OptIn(ExperimentalTestApi::class)
class ChannelRailBadgeTest {

    @Test
    fun channelsBadgeShowsTheRealSum() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                DestinationRail(
                    destination = ThreadDestination.Home,
                    onDestinationChange = {},
                    unreadBadges = mapOf(ThreadDestination.Channels to 7),
                    accountName = "jichang",
                )
            }
        }
        waitForIdle()

        onNodeWithText("7").assertExists()
    }

    @Test
    fun aLargeSumIsClampedTo99Plus() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                DestinationRail(
                    destination = ThreadDestination.Home,
                    onDestinationChange = {},
                    unreadBadges = mapOf(ThreadDestination.Channels to 150),
                    accountName = "jichang",
                )
            }
        }
        waitForIdle()

        onNodeWithText("99+").assertExists()
        onNodeWithText("150").assertDoesNotExist()
    }

    @Test
    fun noDataPaintsNoBadge() = runDesktopComposeUiTest(width = 1280, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                DestinationRail(
                    destination = ThreadDestination.Home,
                    onDestinationChange = {},
                    unreadBadges = emptyMap(),
                    accountName = "jichang",
                )
            }
        }
        waitForIdle()

        // A zero/absent entry must not fall back to a "0" badge.
        onNodeWithText("0").assertDoesNotExist()
        onNodeWithText("99+").assertDoesNotExist()
    }
}
