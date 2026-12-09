package ai.saniou.thread.ui.pilot

import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.v2.channels.ChannelTopicPageV2
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadPaneCount
import ai.saniou.thread.ui.shell.ThreadShellClass
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import ai.saniou.thread.ui.shell.classifyThreadShell
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smoke coverage of the pilot shell: the frame composes, the rail switches destinations,
 * and each of the three panes paints its own empty state instead of placeholder rows.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceSmokeTest {

    @Test
    fun theShellComposesWithAnEmptyCatalogAndAnUnopenedReader() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(channels = emptyList()),
                initialDestination = ThreadDestination.Home,
            )
        }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.Shell).assertExists()
        onNodeWithTag(ThreadShellTestTags.TitleBar).assertExists()
        onNodeWithTag(ThreadShellTestTags.Rail).assertExists()
        // Home is the landing page; the forum workspace is one click away.
        onNodeWithText("继续阅读").assertExists()
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels)).performClick()
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.Page).assertExists()

        // The real catalog answered with nothing, so the directory is just the empty state.
        onNodeWithText("没有板块").assertExists()
        // Right pane: no topic is open yet.
        onNodeWithText("没有打开的主题").assertExists()
    }

    @Test
    fun anEmptyTopicPageRendersItsOwnEmptyState() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val dependencies = WorkspaceChannelDependencies(
            pages = mapOf("c1" to listOf(ChannelTopicPageV2(items = emptyList()))),
        )
        setContent { WorkspaceTestHost(channelDependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels)).performClick()
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertExists()
        onNodeWithText("这个板块还没有主题").assertExists()
        onNodeWithText("没有打开的主题").assertExists()
    }

    @Test
    fun aFailedTopicReadShowsTheErrorStateAndRetriesTheSameLoader() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val dependencies = WorkspaceChannelDependencies(topicsError = "网络连接已断开")
        setContent { WorkspaceTestHost(channelDependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels)).performClick()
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
        val dependencies = WorkspaceChannelDependencies(
            channels = emptyList(),
            catalogError = "目录接口超时",
        )
        setContent { WorkspaceTestHost(channelDependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels)).performClick()
        waitForIdle()
        onNodeWithContentDescription("刷新板块目录").performClick()
        waitForIdle()

        onNodeWithText("板块目录读取失败").assertExists()
        onNodeWithText("目录接口超时").assertExists()
    }

    @Test
    fun everyDestinationIsReachableAndUnmigratedOnesSaySo() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        // The second pilot page is wired: 信息流 renders the real feed, not the placeholder.
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Feed)).performClick()
        waitForIdle()
        onNodeWithTag(ai.saniou.thread.ui.pages.feed.ThreadFeedTestTags.List).assertExists()

        // 书架 reads the real history/read-later stores and starts on 历史.
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Library)).performClick()
        waitForIdle()
        onNodeWithText("稍后读").assertExists()
        onNodeWithText("草稿箱").assertExists()
        onNodeWithText("还没有阅读记录。打开帖子或文章后会出现在这里。").assertExists()

        // 消息 reads the real inbox store and starts on 全部.
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Inbox)).performClick()
        waitForIdle()
        onNodeWithText("提及").assertExists()
        onNodeWithText("消息箱是空的。").assertExists()

        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Chat)).performClick()
        waitForIdle()
        onNodeWithText("当前来源没有可用的聊天连接器。").assertExists()

        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels)).performClick()
        waitForIdle()
        onNodeWithText("综合版").assertExists()
    }

    @Test
    fun theSettingsPageWritesTheAppearanceDocument() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val appearance = WorkspaceAppearanceRepository()
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                settingsDependencies = ThreadSettingsDependencies(
                    appearanceRepository = appearance,
                    settingsRepository = WorkspaceSettingsRepository(),
                    accountRepository = WorkspaceAccountRepository(),
                ),
            )
        }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Settings)).performClick()
        waitForIdle()
        onNodeWithText("外观设置").assertExists()

        onNodeWithText("深色").performClick()
        waitForIdle()
        assertEquals(ThemeMode.DARK, runBlocking { appearance.observe().first() }.themeMode)
    }

    @Test
    fun anUnreadBadgeIsPaintedOnlyWhenTheCountIsReal() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                unreadBadges = mapOf(ThreadDestination.Inbox to 3),
            )
        }
        waitForIdle()

        onNodeWithText("3").assertExists()
    }

    @Test
    fun aMediumWindowShowsTwoPanesAndTheReaderReplacesTheTopicsOnSelection() =
        runDesktopComposeUiTest(width = 900, height = 800) {
            val channels = WorkspaceChannelDependencies()
            setContent { WorkspaceTestHost(channelDependencies = channels) }
            waitForIdle()

            onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels)).performClick()
            waitForIdle()
            // 720–1023: directory + one right pane, no reader yet.
            onNodeWithTag(ThreadChannelsTestTags.Directory).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.TopicList).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.Reader).assertDoesNotExist()

            onNodeWithText("综合版").performClick()
            waitForIdle()
            onNodeWithText("真实主题标题").performClick()
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.TopicList).assertDoesNotExist()

            onNodeWithContentDescription("返回主题列表").performClick()
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.TopicList).assertExists()
        }

    @Test
    fun aNarrowWindowUsesTheBottomBarAndDrillsDownOneColumnAtATime() =
        runDesktopComposeUiTest(width = 600, height = 800) {
            setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
            waitForIdle()

            onNodeWithTag(ThreadShellTestTags.BottomBar).assertExists()
            onNodeWithTag(ThreadShellTestTags.Rail).assertDoesNotExist()
            onNodeWithContentDescription(ThreadDestination.Channels.label).performClick()
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.Directory).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.TopicList).assertDoesNotExist()

            onNodeWithText("综合版").performClick()
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.TopicList).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.Directory).assertDoesNotExist()

            onNodeWithContentDescription("返回板块目录").performClick()
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.Directory).assertExists()
        }

    @Test
    fun theShellBreakpointsFollowTheContract() {
        assertEquals(ThreadShellClass.Compact, classifyThreadShell(719.dp))
        assertEquals(ThreadShellClass.Medium, classifyThreadShell(720.dp))
        assertEquals(ThreadShellClass.Medium, classifyThreadShell(1023.dp))
        assertEquals(ThreadShellClass.Regular, classifyThreadShell(1024.dp))
        assertEquals(ThreadShellClass.Regular, classifyThreadShell(1439.dp))
        assertEquals(ThreadShellClass.Wide, classifyThreadShell(1440.dp))

        assertEquals(ThreadPaneCount.One, ThreadShellClass.Compact.panes)
        assertEquals(ThreadPaneCount.Two, ThreadShellClass.Medium.panes)
        assertEquals(ThreadPaneCount.Three, ThreadShellClass.Regular.panes)
        assertEquals(ThreadPaneCount.Three, ThreadShellClass.Wide.panes)
        assertTrue(ThreadShellClass.Compact.bottomNavigation)
        assertTrue(!ThreadShellClass.Wide.bottomNavigation)
    }
}
