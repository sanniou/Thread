package ai.saniou.thread.feature.channels

import ai.saniou.thread.feature.ChannelScreen
import ai.saniou.thread.feature.TestTheme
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
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChannelPageSmokeTest {

    @Composable
    private fun Host(width: Dp, height: Dp) {
        val dependencies = remember { FakeChannelDependencies() }
        TestTheme(width = width, height = height) {
            ChannelScreen(dependencies = dependencies, sourceId = "nmb")
        }
    }

    @Composable
    private fun SearchHost(
        width: Dp,
        height: Dp,
        dependencies: FakeChannelDependencies,
    ) {
        TestTheme(width = width, height = height) {
            ChannelScreen(dependencies = dependencies, sourceId = "nmb")
        }
    }

    private fun searchableDependencies() = FakeChannelDependencies(
        source = testChannelSource.copy(supportsInChannelSearch = true),
    ).apply {
        searchPages = mapOf(
            "协程" to listOf(
                ChannelTopicPage(
                    items = listOf(testChannelTopic("s1", "协程调度器笔记")),
                    nextToken = PageToken("2"),
                ),
                ChannelTopicPage(items = listOf(testChannelTopic("s2", "协程取消"))),
            ),
        )
    }

    @Test
    fun aChannelRouteOpensOnItsBoardWithoutRenderingASecondCatalog() = runComposeUiTest {
        val dependencies = FakeChannelDependencies()
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreen(
                    dependencies = dependencies,
                    sourceId = "nmb",
                    initialChannelId = "2",
                    topicsOnly = true,
                )
            }
        }
        waitForIdle()

        // The linked board's topics are on screen, and its catalog row is not repeated.
        onNodeWithText("Compose 布局怎么选").assertExists()
        onNodeWithText("综合版").assertDoesNotExist()
        assertEquals(
            listOf(Triple<String, String, PageToken?>("nmb", "2", null)),
            dependencies.topicRequests,
        )
    }

    @Test
    fun anInForumSearchBoxOnlyAppearsWhenTheSourceDeclaresIt() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        // The default fixture source has no in-forum endpoint, so no box is offered.
        onNodeWithText("在「综合版」内搜索").assertDoesNotExist()
    }

    @Test
    fun typingInTheForumBoxReplacesTheTopicListWithTheSearchPane() = runComposeUiTest {
        val dependencies = searchableDependencies()
        setContent { SearchHost(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithText("技术版").performClick()
        waitForIdle()

        onAllNodes(hasSetTextAction())[1].performTextInput("协程")
        onNodeWithText("搜索").performClick()
        waitForIdle()

        assertEquals(
            listOf<Pair<String, PageToken?>>("协程" to null),
            dependencies.searchRequests,
        )
        onNodeWithTag("thread-channel-search").assertExists()
        onNodeWithText("协程调度器笔记").assertExists()
        onNodeWithText("Compose 布局怎么选").assertDoesNotExist()
        onNodeWithText("退出搜索").assertExists()
    }

    @Test
    fun leavingTheInForumSearchRestoresTheChannelTopics() = runComposeUiTest {
        val dependencies = searchableDependencies()
        setContent { SearchHost(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithText("技术版").performClick()
        waitForIdle()
        onAllNodes(hasSetTextAction())[1].performTextInput("协程")
        onNodeWithText("搜索").performClick()
        waitForIdle()
        onNodeWithText("退出搜索").performClick()
        waitForIdle()

        onNodeWithTag("thread-channel-search").assertDoesNotExist()
        onNodeWithText("Compose 布局怎么选").assertExists()
    }

    @Test
    fun desktopRendersGroupedChannelsThenTopics() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag("feature-thread-channels-page").assertExists()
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
                    ChannelTopicHub(
                        id = "hub-1",
                        name = "秋季摄影",
                        description = "记录城市里的秋天。",
                    ),
                ),
            ),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ChannelScreen(dependencies = dependencies, sourceId = "nmb")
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
