package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsPaneWidths
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Focused E1 coverage: three panes, board rail labels, the new channel row and dividers. */
@OptIn(ExperimentalTestApi::class)
class ThreadChannelsThreePaneTest {

    @Test
    fun threePanesAndBoardRailLabelsAt1024() = runDesktopComposeUiTest(width = 1024, height = 800) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ChannelList).assertWidthIsEqualTo(260.dp)
        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertWidthIsEqualTo(320.dp)
        onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()

        listOf("首页", "版块", "动态", "收藏", "消息").forEach { label ->
            assertTrue(
                onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty(),
                "missing rail label $label",
            )
        }
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Settings)).assertDoesNotExist()
        onNodeWithTag(ThreadShellTestTags.AccountButton).performClick()
        waitForIdle()
        onNodeWithText(ThreadDestination.Settings.label).assertExists()
        onNodeWithText(ThreadDestination.Chat.label).assertExists()
    }

    @Test
    fun below1024KeepsTheStageSwap() = runDesktopComposeUiTest(width = 900, height = 800) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ChannelList).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertDoesNotExist()
        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.ChannelList).assertDoesNotExist()
        onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()
    }

    @Test
    fun channelRowShowsRealStatsAndTheScopeIsAPopup() = runDesktopComposeUiTest(width = 1024, height = 800) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.channelRow("c1")).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.channelStats("c1"), useUnmergedTree = true)
            .assertTextEquals("120 主题 · 860 回复")

        onNodeWithTag(ThreadChannelsTestTags.ScopeControl).performClick()
        waitForIdle()
        onNodeWithText("✓ 推荐").assertExists()
        onNodeWithText("关注").performClick()
        waitForIdle()
        onNodeWithText("来源不支持加入板块").assertExists()
    }

    @Test
    fun theSearchEntryOpensTheGlobalSearchSurface() = runDesktopComposeUiTest(width = 1024, height = 800) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.GlobalSearch).performClick()
        waitForIdle()
        // The global surface, not a catalog-only filter: its own placeholder is present.
        onNodeWithText("搜索帖子、用户或板块…").assertExists()
    }

    /**
     * E7 moved 发帖 by width: the board's 站帖 panel owns the whole pane at a wide window, and
     * only medium/compact keep the floating 560dp card. This is the wide half.
     */
    @Test
    fun composeOwnsTheFullPaneAtAWideWindow() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val source = threadTestSource.copy(
            capabilities = threadTestSource.capabilities.copy(supportsTopicCreation = true),
        )
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(source = source, supportsComposing = true),
            )
        }
        waitForIdle()

        onNodeWithText("综合版").performClick()
        waitForIdle()
        // Both the list header and the channel header offer 发帖; either opens the same card.
        onAllNodesWithTag(ThreadChannelsTestTags.ComposeAction).onFirst().performClick()
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.ComposeCard).assertDoesNotExist()
        // The live panes stay composed behind the overlay.
        onNodeWithTag(ThreadChannelsTestTags.ChannelList).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()
    }

    @Test
    fun directoryModalIsWideEnoughForItsCategoryRail() = runDesktopComposeUiTest(width = 1024, height = 800) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
        waitForIdle()
        // The content sits inside the dialog's 24dp padding; its parent is the 560 card.
        onNodeWithTag(ThreadChannelsTestTags.Directory).onParent()
            .assertWidthIsEqualTo(560.dp)
    }

    @Test
    fun draggingThePaneDividerReportsTheNewWidth() = runDesktopComposeUiTest(width = 1024, height = 800) {
        var persisted: ThreadChannelsPaneWidths? = null
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                onChannelsPaneWidthsChange = { persisted = it },
            )
        }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ChannelDivider).performTouchInput {
            swipe(center, center + Offset(60.dp.toPx(), 0f), durationMillis = 300)
        }
        waitForIdle()
        val widths = assertNotNull(persisted)
        assertTrue(widths.channelList > 260.dp, "divider must widen the list, got ${widths.channelList}")
    }
}
