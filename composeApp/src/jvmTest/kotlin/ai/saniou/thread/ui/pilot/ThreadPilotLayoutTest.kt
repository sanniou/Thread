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
 * The rail is one 72dp column at every width, the three workspace lists keep their fixed
 * board widths (240 / 320 / 360) at 1440×900, and the three continuous columns share one
 * top edge so their 56dp headers sit on the same line.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceLayoutTest {

    @Test
    fun railAndListsKeepTheBoardWidthsAt1440() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.Rail).assertWidthIsEqualTo(72.dp)
        onNodeWithTag(ThreadShellTestTags.railItem(ThreadDestination.Channels))
            .assertWidthIsEqualTo(56.dp)
            .assertHeightIsEqualTo(56.dp)
        onNodeWithTag(ThreadChannelsTestTags.Directory).assertWidthIsEqualTo(240.dp)
        val directoryTop = onNodeWithTag(ThreadChannelsTestTags.Directory)
            .fetchSemanticsNode().positionInRoot.y

        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.TopicList).assertWidthIsEqualTo(320.dp)
        val topicTop = onNodeWithTag(ThreadChannelsTestTags.TopicList)
            .fetchSemanticsNode().positionInRoot.y
        val readerTop = onNodeWithTag(ThreadChannelsTestTags.Reader)
            .fetchSemanticsNode().positionInRoot.y
        assertEquals(directoryTop, topicTop, "the directory and topic panes must share a top edge")
        assertEquals(directoryTop, readerTop, "the reader pane must share the same top edge")

        onNodeWithText(ThreadDestination.Feed.label).performClick()
        waitForIdle()

        onNodeWithTag(ThreadFeedTestTags.List).assertWidthIsEqualTo(360.dp)
        onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).assertHeightIsEqualTo(64.dp)
    }
}
