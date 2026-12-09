package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.feature.ChannelScreen
import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 分享 forum on the Channels surface.
 *
 * The page is the only place that can prove the two halves agree: the header renders the
 * entry only when the board has a canonical URL, and a platform refusal reaches the reader
 * through the page's existing notice strip (no new toast host was invented for it).
 */
@OptIn(ExperimentalTestApi::class)
class ChannelSharePageTest {

    private val tiebaSource = ChannelSource(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSource.Tieba,
    )
    private val tiebaChannels = listOf(
        ChannelItem(id = "42", name = "孙吧", groupId = "g", groupName = "关注", topicCount = 3),
    )
    private val tiebaTopics = mapOf(
        "42" to listOf(
            ChannelTopicPage(items = listOf(testChannelTopic("t1", "今天的帖子"))),
        ),
    )

    private fun tiebaDependencies() = FakeChannelDependencies(
        channels = tiebaChannels,
        topicPages = tiebaTopics,
        source = tiebaSource,
    )

    @Test
    fun theBoardHeaderSharesItsCanonicalUrl() = runComposeUiTest {
        val dependencies = tiebaDependencies()
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreen(
                    dependencies = dependencies,
                    sourceId = "tieba",
                    initialChannelId = "42",
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("分享板块").performClick()
        waitForIdle()

        assertEquals(
            listOf("孙吧" to "https://tieba.baidu.com/f?kw=%E5%AD%99%E5%90%A7"),
            dependencies.shares,
        )
        onNodeWithText("已分享").assertExists()
    }

    @Test
    fun aPlatformRefusalIsRenderedOnThePageNotice() = runComposeUiTest {
        val dependencies = tiebaDependencies()
        dependencies.shareResult =
            Result.failure(UnsupportedOperationException("系统分享面板不可用"))
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreen(
                    dependencies = dependencies,
                    sourceId = "tieba",
                    initialChannelId = "42",
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("分享板块").performClick()
        waitForIdle()

        onNodeWithText("分享失败：系统分享面板不可用").assertExists()
    }

    @Test
    fun aSourceWithoutACanonicalBoardUrlHasNoShareEntry() = runComposeUiTest {
        // NMB declares no public web root, so there is no link to hand to the platform and
        // the header keeps the entry off instead of rendering a button that cannot work.
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreen(
                    dependencies = FakeChannelDependencies(),
                    sourceId = "nmb",
                    initialChannelId = "2",
                )
            }
        }
        waitForIdle()

        onNodeWithText("Compose 布局怎么选").assertExists()
        onNodeWithContentDescription("分享板块").assertDoesNotExist()
    }
}
