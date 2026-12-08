package ai.saniou.thread.v3.pilot

import ai.saniou.thread.v3.pages.channels.V3ChannelsTestTags
import ai.saniou.thread.v3.pages.feed.V3FeedTestTags
import ai.saniou.thread.v3.shell.ThreadV3Destination
import ai.saniou.thread.v3.shell.ThreadV3ShellTestTags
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
class V3PilotLayoutTest {

    @Test
    fun railAndListsKeepTheBoardWidthsAt1440() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent { V3PilotTestHost(channelDependencies = V3PilotChannelDependencies()) }
        waitForIdle()

        onNodeWithTag(ThreadV3ShellTestTags.Rail).assertWidthIsEqualTo(72.dp)
        onNodeWithTag(ThreadV3ShellTestTags.railItem(ThreadV3Destination.Channels))
            .assertWidthIsEqualTo(56.dp)
            .assertHeightIsEqualTo(56.dp)
        onNodeWithTag(V3ChannelsTestTags.Directory).assertWidthIsEqualTo(240.dp)
        val directoryTop = onNodeWithTag(V3ChannelsTestTags.Directory)
            .fetchSemanticsNode().positionInRoot.y

        onNodeWithText("综合版").performClick()
        waitForIdle()

        onNodeWithTag(V3ChannelsTestTags.TopicList).assertWidthIsEqualTo(320.dp)
        val topicTop = onNodeWithTag(V3ChannelsTestTags.TopicList)
            .fetchSemanticsNode().positionInRoot.y
        val readerTop = onNodeWithTag(V3ChannelsTestTags.Reader)
            .fetchSemanticsNode().positionInRoot.y
        assertEquals(directoryTop, topicTop, "the directory and topic panes must share a top edge")
        assertEquals(directoryTop, readerTop, "the reader pane must share the same top edge")

        onNodeWithText(ThreadV3Destination.Feed.label).performClick()
        waitForIdle()

        onNodeWithTag(V3FeedTestTags.List).assertWidthIsEqualTo(360.dp)
        onNodeWithTag(V3FeedTestTags.row("nmb:t1")).assertHeightIsEqualTo(64.dp)
    }
}
