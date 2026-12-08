package ai.saniou.thread.v3.pilot

import ai.saniou.thread.v2.channels.ChannelTopicPageV2
import ai.saniou.thread.v3.pages.channels.V3ChannelsTestTags
import ai.saniou.thread.v3.shell.ThreadV3Destination
import ai.saniou.thread.v3.shell.ThreadV3PaneCount
import ai.saniou.thread.v3.shell.ThreadV3ShellClass
import ai.saniou.thread.v3.shell.ThreadV3ShellTestTags
import ai.saniou.thread.v3.shell.classifyThreadV3Shell
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smoke coverage of the pilot shell: the frame composes, the rail switches destinations,
 * and each of the three panes paints its own empty state instead of placeholder rows.
 */
@OptIn(ExperimentalTestApi::class)
class V3PilotSmokeTest {

    @Test
    fun theShellComposesWithAnEmptyCatalogAndAnUnopenedReader() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            V3PilotTestHost(channelDependencies = V3PilotChannelDependencies(channels = emptyList()))
        }
        waitForIdle()

        onNodeWithTag(ThreadV3ShellTestTags.Shell).assertExists()
        onNodeWithTag(ThreadV3ShellTestTags.TitleBar).assertExists()
        onNodeWithTag(ThreadV3ShellTestTags.Rail).assertExists()
        onNodeWithTag(V3ChannelsTestTags.Page).assertExists()

        // Left pane: the real catalog answered with nothing.
        onNodeWithTag(V3ChannelsTestTags.Directory).assertExists()
        onNodeWithText("没有板块").assertExists()
        // Right pane: no topic is open yet.
        onNodeWithText("没有打开的主题").assertExists()
    }

    @Test
    fun anEmptyTopicPageRendersItsOwnEmptyState() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val dependencies = V3PilotChannelDependencies(
            pages = mapOf("c1" to listOf(ChannelTopicPageV2(items = emptyList()))),
        )
        setContent { V3PilotTestHost(channelDependencies = dependencies) }
        waitForIdle()

        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(V3ChannelsTestTags.TopicList).assertExists()
        onNodeWithText("这个板块还没有主题").assertExists()
        onNodeWithText("没有打开的主题").assertExists()
    }

    @Test
    fun aFailedTopicReadShowsTheErrorStateAndRetriesTheSameLoader() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val dependencies = V3PilotChannelDependencies(topicsError = "网络连接已断开")
        setContent { V3PilotTestHost(channelDependencies = dependencies) }
        waitForIdle()

        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("主题读取失败").assertExists()
        onNodeWithText("网络连接已断开").assertExists()

        dependencies.topicsError = null
        onNodeWithText("重试").performClick()
        waitForIdle()

        onNodeWithText("真实主题标题").assertExists()
        assertTrue(dependencies.topicRequests.size >= 2, "retry must call the topic loader again")
    }

    @Test
    fun aFailedCatalogRefreshShowsTheDirectoryErrorState() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val dependencies = V3PilotChannelDependencies(
            channels = emptyList(),
            catalogError = "目录接口超时",
        )
        setContent { V3PilotTestHost(channelDependencies = dependencies) }
        waitForIdle()

        onNodeWithContentDescription("刷新板块目录").performClick()
        waitForIdle()

        onNodeWithText("板块目录读取失败").assertExists()
        onNodeWithText("目录接口超时").assertExists()
    }

    @Test
    fun everyDestinationIsReachableAndUnmigratedOnesSaySo() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent { V3PilotTestHost(channelDependencies = V3PilotChannelDependencies()) }
        waitForIdle()

        // The second pilot page is wired: 信息流 renders the real feed, not the placeholder.
        onNodeWithText(ThreadV3Destination.Feed.label).performClick()
        waitForIdle()
        onNodeWithTag(ai.saniou.thread.v3.pages.feed.V3FeedTestTags.List).assertExists()

        // A destination that is still v2-only says so instead of painting placeholder rows.
        onNodeWithText(ThreadV3Destination.Library.label).performClick()
        waitForIdle()
        onNodeWithText("还没迁移到 v3").assertExists()

        onNodeWithText("回到板块").performClick()
        waitForIdle()
        onNodeWithText("综合版").assertExists()
    }

    @Test
    fun anUnreadBadgeIsPaintedOnlyWhenTheCountIsReal() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            V3PilotTestHost(
                channelDependencies = V3PilotChannelDependencies(),
                unreadBadges = mapOf(ThreadV3Destination.Inbox to 3),
            )
        }
        waitForIdle()

        onNodeWithText("3").assertExists()
    }

    @Test
    fun aMediumWindowShowsTwoPanesAndTheReaderReplacesTheTopicsOnSelection() =
        runDesktopComposeUiTest(width = 900, height = 800) {
            val channels = V3PilotChannelDependencies()
            setContent { V3PilotTestHost(channelDependencies = channels) }
            waitForIdle()

            // 720–1023: directory + one right pane, no reader yet.
            onNodeWithTag(V3ChannelsTestTags.Directory).assertExists()
            onNodeWithTag(V3ChannelsTestTags.TopicList).assertExists()
            onNodeWithTag(V3ChannelsTestTags.Reader).assertDoesNotExist()

            onNodeWithText("综合版").performClick()
            waitForIdle()
            onNodeWithText("真实主题标题").performClick()
            waitForIdle()

            onNodeWithTag(V3ChannelsTestTags.Reader).assertExists()
            onNodeWithTag(V3ChannelsTestTags.TopicList).assertDoesNotExist()

            onNodeWithContentDescription("返回主题列表").performClick()
            waitForIdle()
            onNodeWithTag(V3ChannelsTestTags.TopicList).assertExists()
        }

    @Test
    fun aNarrowWindowUsesTheBottomBarAndDrillsDownOneColumnAtATime() =
        runDesktopComposeUiTest(width = 600, height = 800) {
            setContent { V3PilotTestHost(channelDependencies = V3PilotChannelDependencies()) }
            waitForIdle()

            onNodeWithTag(ThreadV3ShellTestTags.BottomBar).assertExists()
            onNodeWithTag(ThreadV3ShellTestTags.Rail).assertDoesNotExist()
            onNodeWithTag(V3ChannelsTestTags.Directory).assertExists()
            onNodeWithTag(V3ChannelsTestTags.TopicList).assertDoesNotExist()

            onNodeWithText("综合版").performClick()
            waitForIdle()
            onNodeWithTag(V3ChannelsTestTags.TopicList).assertExists()
            onNodeWithTag(V3ChannelsTestTags.Directory).assertDoesNotExist()

            onNodeWithContentDescription("返回板块目录").performClick()
            waitForIdle()
            onNodeWithTag(V3ChannelsTestTags.Directory).assertExists()
        }

    @Test
    fun theShellBreakpointsFollowTheContract() {
        assertEquals(ThreadV3ShellClass.Compact, classifyThreadV3Shell(719.dp))
        assertEquals(ThreadV3ShellClass.Medium, classifyThreadV3Shell(720.dp))
        assertEquals(ThreadV3ShellClass.Medium, classifyThreadV3Shell(1023.dp))
        assertEquals(ThreadV3ShellClass.Regular, classifyThreadV3Shell(1024.dp))
        assertEquals(ThreadV3ShellClass.Regular, classifyThreadV3Shell(1439.dp))
        assertEquals(ThreadV3ShellClass.Wide, classifyThreadV3Shell(1440.dp))

        assertEquals(ThreadV3PaneCount.One, ThreadV3ShellClass.Compact.panes)
        assertEquals(ThreadV3PaneCount.Two, ThreadV3ShellClass.Medium.panes)
        assertEquals(ThreadV3PaneCount.Three, ThreadV3ShellClass.Regular.panes)
        assertEquals(ThreadV3PaneCount.Three, ThreadV3ShellClass.Wide.panes)
        assertTrue(ThreadV3ShellClass.Wide.labelledRail)
        assertTrue(!ThreadV3ShellClass.Regular.labelledRail)
        assertTrue(ThreadV3ShellClass.Compact.bottomNavigation)
    }
}
