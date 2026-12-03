package ai.saniou.thread.v2.channels

import ai.saniou.thread.v2.ChannelScreenV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChannelPageV2SmokeTest {

    @Composable
    private fun Host(width: Dp, height: Dp) {
        val dependencies = remember { FakeChannelDependencies() }
        V2TestTheme(width = width, height = height) {
            ChannelScreenV2(dependencies = dependencies, sourceId = "nmb")
        }
    }

    @Test
    fun desktopRendersGroupedChannelsThenTopics() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag("v2-channels-page").assertExists()
        onNodeWithText("综合").assertExists()
        onNodeWithText("技术").assertExists()
        onNodeWithText("综合版").assertExists()
        onNodeWithText("Compose 布局怎么选").assertDoesNotExist()

        onNodeWithText("技术版").performClick()
        waitForIdle()

        onNodeWithText("Compose 布局怎么选").assertExists()
        onNodeWithText("置顶").assertExists()
        onNodeWithContentDescription("返回板块列表").assertDoesNotExist()
    }

    @Test
    fun phoneChannelListOpensTopicsAndBackReturns() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp) }
        waitForIdle()

        onNodeWithText("综合版").assertExists()
        onNodeWithText("Compose 布局怎么选").assertDoesNotExist()

        onNodeWithText("技术版").performClick()
        waitForIdle()

        onNodeWithText("Compose 布局怎么选").assertExists()
        onNodeWithContentDescription("返回板块列表").assertExists()

        onNodeWithContentDescription("返回板块列表").performClick()
        waitForIdle()

        onNodeWithText("综合版").assertExists()
        onNodeWithText("Compose 布局怎么选").assertDoesNotExist()
    }

    @Test
    fun clientFilterNarrowsChannelsAndClearRestoresThem() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNode(hasSetTextAction()).performTextInput("不存在")
        waitForIdle()

        onNodeWithText("没有匹配的板块").assertExists()
        onNodeWithText("综合版").assertDoesNotExist()

        onNodeWithText("清除筛选").performClick()
        waitForIdle()

        onNodeWithText("综合版").assertExists()
        onNodeWithText("技术版").assertExists()
    }

    @Test
    fun topicHubActionListsRealHubsAndOpensTheSelectedOne() = runComposeUiTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsTopicHub = true),
            topicHubsResult = Result.success(
                listOf(
                    ChannelTopicHubV2(
                        id = "hub-1",
                        name = "秋季摄影",
                        description = "记录城市里的秋天。",
                    ),
                ),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreenV2(dependencies = dependencies, sourceId = "nmb")
            }
        }
        waitForIdle()

        onNodeWithContentDescription("话题聚合").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("秋季摄影").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("秋季摄影").performClick()
        waitForIdle()
        assertEquals(listOf("hub-1"), dependencies.openedTopicHubs.map { it.id })
    }

    @Test
    fun loadMoreAppendsTheNextPage() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithText("第三页主题").assertDoesNotExist()

        onNodeWithText("加载更多").performClick()
        waitForIdle()

        onNodeWithText("第三页主题").assertExists()
        onNodeWithText("没有更多主题了").assertExists()
    }

    @Test
    fun childChannelExpandsUnderItsParent() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("Kotlin").assertDoesNotExist()
        onNodeWithContentDescription("展开 技术版 的子板块").performClick()
        waitForIdle()
        onNodeWithText("Kotlin").assertExists()

        onNodeWithContentDescription("收起 技术版 的子板块").performClick()
        waitForIdle()
        onNodeWithText("Kotlin").assertDoesNotExist()
    }
}
