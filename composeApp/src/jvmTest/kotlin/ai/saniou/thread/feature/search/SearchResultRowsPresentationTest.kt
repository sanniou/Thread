package ai.saniou.thread.feature.search

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test

/**
 * G5a: the topic/post result rows read `showAuthorAvatar` instead of always painting a disc.
 *
 * An A岛/NMB hit keeps the avatar slot but paints no initials disc (the source sends no
 * portrait), and its author label — the hash — is still printed in the meta line. Tieba keeps
 * both its disc and its display name.
 */
@OptIn(ExperimentalTestApi::class)
class SearchResultRowsPresentationTest {

    private fun nmbTopic() = SearchTopic(
        id = "1001",
        sourceId = "nmb",
        sourceName = "A岛",
        title = "（无标题）",
        excerpt = "主楼正文",
        authorName = "po-hash",
        showAuthorAvatar = false,
        replyCount = 3,
        channelName = "综合版1",
        timeLabel = "刚刚",
        link = "",
    )

    private fun tiebaTopic() = SearchTopic(
        id = "2002",
        sourceId = "tieba",
        sourceName = "贴吧",
        title = "贴吧标题",
        excerpt = "正文",
        authorName = "吧友甲",
        replyCount = 1,
        channelName = "开发",
        timeLabel = "刚刚",
        link = "",
    )

    private fun nmbPost() = SearchPost(
        id = "12345",
        topicId = "1001",
        sourceId = "nmb",
        sourceName = "A岛",
        topicTitle = "（无标题）",
        excerpt = "回复正文",
        authorName = "hash-12345",
        showAuthorAvatar = false,
        timeLabel = "刚刚",
    )

    private fun tiebaPost() = SearchPost(
        id = "r2",
        topicId = "2002",
        sourceId = "tieba",
        sourceName = "贴吧",
        topicTitle = "贴吧标题",
        excerpt = "回复正文",
        authorName = "吧友乙",
        timeLabel = "刚刚",
    )

    @Test
    fun nmbTopicHitNamesTheHashWithoutADisc() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                TopicRow(hit = nmbTopic(), selected = false, onClick = {})
            }
        }
        waitForIdle()

        onAllNodesWithText("po-hash", substring = true).onFirst().assertExists()
        onAllNodesWithText("P").assertCountEquals(0)
    }

    @Test
    fun tiebaTopicHitKeepsItsDiscAndName() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                TopicRow(hit = tiebaTopic(), selected = false, onClick = {})
            }
        }
        waitForIdle()

        onAllNodesWithText("吧友甲", substring = true).onFirst().assertExists()
        onAllNodesWithText("吧").onFirst().assertExists()
    }

    @Test
    fun nmbPostHitNamesTheHashWithoutADisc() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostRow(hit = nmbPost(), selected = false, onClick = {})
            }
        }
        waitForIdle()

        onAllNodesWithText("hash-12345", substring = true).onFirst().assertExists()
        onAllNodesWithText("H").assertCountEquals(0)
    }

    @Test
    fun tiebaPostHitKeepsItsDiscAndName() = runDesktopComposeUiTest(width = 960, height = 640) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostRow(hit = tiebaPost(), selected = false, onClick = {})
            }
        }
        waitForIdle()

        onAllNodesWithText("吧友乙", substring = true).onFirst().assertExists()
        onAllNodesWithText("吧").onFirst().assertExists()
    }
}
