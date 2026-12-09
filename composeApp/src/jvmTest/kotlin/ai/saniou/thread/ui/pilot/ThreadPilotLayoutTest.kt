package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.feed.ThreadFeedTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Board geometry of the m28171 pilot, asserted on measured layout instead of pixels.
 *
 * The rail is one 72dp column at every width, the selected plate fills it, and the three
 * Channels columns share one top edge at 1440×900 (260 / 320 / reader).
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceLayoutTest {

    @Test
    fun railAndListsKeepTheBoardWidthsAt1440() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.Rail).assertWidthIsEqualTo(72.dp)
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels))
            .assertWidthIsEqualTo(72.dp)
            .assertHeightIsEqualTo(56.dp)
        onNodeWithTag(ThreadChannelsTestTags.ChannelList).assertWidthIsEqualTo(260.dp)
        val listTop = onNodeWithTag(ThreadChannelsTestTags.ChannelList)
            .fetchSemanticsNode().positionInRoot.y

        onNodeWithText("综合版").performClick()
        waitForIdle()

        // Three live panes at 1440: the channel list stays while the topic list fills in.
        onNodeWithTag(ThreadChannelsTestTags.ChannelList).assertExists()
        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertWidthIsEqualTo(320.dp)
        val topicTop = onNodeWithTag(ThreadChannelsTestTags.TopicList)
            .fetchSemanticsNode().positionInRoot.y
        val readerTop = onNodeWithTag(ThreadChannelsTestTags.Reader)
            .fetchSemanticsNode().positionInRoot.y
        assertEquals(listTop, topicTop, "the list and topic panes must share a top edge")
        assertEquals(listTop, readerTop, "the reader pane must share the same top edge")

        onNodeWithText(ThreadDestination.Feed.label).performClick()
        waitForIdle()

        onNodeWithTag(ThreadFeedTestTags.List).assertWidthIsEqualTo(360.dp)
        onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).assertHeightIsEqualTo(64.dp)
    }
}
