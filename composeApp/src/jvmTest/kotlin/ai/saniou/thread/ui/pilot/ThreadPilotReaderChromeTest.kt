package ai.saniou.thread.ui.pilot

import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reader-chrome rules that are not wiring: the floor rail really scrolls, the dock's primary
 * button follows the store's own `canSend`, the character count exists only because the source
 * declares a ceiling, and `Ctrl+Enter` goes through the same send port as the button.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceReaderChromeTest {

    private fun ComposeUiTest.openTopic(threads: WorkspaceThreadDependencies) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                threadDependencies = threads,
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()
    }

    @Test
    fun theChannelHeaderPrintsTheCatalogCountersAndNoInventedToday() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()

            // topicCount / postCount of the catalog row, printed by the header and the
            // still-visible channel list row; nothing else.
            onAllNodesWithText("120 主题 · 860 回复").onFirst().assertExists()
            // The description lives in the header and in the still-visible channel row of
            // the three-pane layout — two real catalog copies, no invented text.
            onAllNodesWithText("闲聊与日常").assertCountEquals(2)
            onNodeWithText("今日", substring = true).assertDoesNotExist()
        }

    @Test
    fun theSortRowAsksTheSourceForTheOrderTheReaderChose() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val channels = WorkspaceChannelDependencies()
            setContent { WorkspaceTestHost(channelDependencies = channels) }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()

            onNodeWithText("发贴时间").performClick()
            waitForIdle()

            assertEquals(ChannelTopicSort.SendTime, channels.sortRequests.last())
            assertEquals("c1", channels.topicRequests.last().second)
        }

    @Test
    fun theFloorRailJumpsToTheClickedFloor() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val threads = WorkspaceThreadDependencies(
            page = { request: ThreadRequest ->
                Result.success(threadTestThreadPage(request.topicId, postCount = 30))
            },
        )
        openTopic(threads)

        onNodeWithTag(ThreadChannelsTestTags.FloorRail).assertExists()
        // Floor 30 is far below the fold, so the lazy list has not composed it yet.
        onNodeWithText("第 30 楼正文。").assertDoesNotExist()

        onNodeWithContentDescription("跳到第 30 楼").performClick()
        waitForIdle()

        onNodeWithText("第 30 楼正文。").assertExists()
    }

    @Test
    fun theComposerEnablesSendOnlyWhenTheDraftCarriesText() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            openTopic(WorkspaceThreadDependencies())

            onNodeWithContentDescription("发送").assertIsNotEnabled()

            onNodeWithContentDescription("回复内容").performTextInput("好")
            waitForIdle()

            onNodeWithContentDescription("发送").assertIsEnabled()
        }

    @Test
    fun theCharacterCountExistsOnlyBecauseTheSourceDeclaresALimit() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            openTopic(WorkspaceThreadDependencies())

            // The board hides the counter until the draft is close to the limit.
            onNodeWithText("0/500").assertDoesNotExist()

            onNodeWithContentDescription("回复内容").performTextInput("x".repeat(485))
            waitForIdle()

            onNodeWithText("485/500").assertExists()
        }

    @Test
    fun ctrlEnterSendsThroughTheSamePortAsTheButton() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = WorkspaceThreadDependencies()
            openTopic(threads)

            onNodeWithContentDescription("回复内容").performTextInput("键盘发送")
            onNodeWithContentDescription("回复内容").performKeyInput {
                keyDown(Key.CtrlLeft)
                keyDown(Key.Enter)
                keyUp(Key.Enter)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()

            assertEquals("键盘发送", threads.replies.single().text)
            assertEquals("t1", threads.replies.single().topicId)
        }
}
