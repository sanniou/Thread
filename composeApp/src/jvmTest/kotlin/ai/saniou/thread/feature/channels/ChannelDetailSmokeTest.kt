package ai.saniou.thread.feature.channels

import ai.saniou.thread.feature.ChannelScreen
import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChannelDetailSmokeTest {

    private val supportedSource = testChannelSource.copy(supportsForumDetail = true)

    @Composable
    private fun Host(
        dependencies: FakeChannelDependencies,
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
    ) {
        val remembered = remember { dependencies }
        TestTheme(width = width, height = height) {
            ChannelScreen(dependencies = remembered, sourceId = "nmb")
        }
    }

    private fun supported(
        details: Map<String, ChannelDetail> = mapOf("2" to testForumDetail),
    ): FakeChannelDependencies = FakeChannelDependencies(
        source = supportedSource,
        forumDetails = details,
    )

    @Test
    fun detailActionAppearsOnlyWhenTheConnectorExists() = runComposeUiTest {
        setContent { Host(FakeChannelDependencies(source = testChannelSource)) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").assertDoesNotExist()
    }

    @Test
    fun detailSheetShowsTheRealProfileMembersAndHotThreads() = runComposeUiTest {
        val dependencies = supported()
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithTag("thread-channel-detail-sheet").assertExists()
        onAllNodesWithText("技术吧")[0].assertExists()
        onNodeWithText("讨论工程实践与工具链。").assertExists()
        onNodeWithText("已关注").assertExists()
        onNodeWithText("阿岛").assertExists()
        onNodeWithText("热门主题").assertExists()
        onNodeWithText("Compose 桌面端布局复盘").assertExists()
        assertEquals(listOf("nmb" to "2"), dependencies.detailRequests)
    }

    @Test
    fun hotThreadOpensTheExistingThreadRouteAndTheSheetDismisses() = runComposeUiTest {
        val dependencies = supported()
        setContent { Host(dependencies) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithText("Kotlin 协程调试笔记").performClick()
        waitForIdle()

        assertEquals(listOf("hot2"), dependencies.openedThreads.map { it.topicId })

        onNodeWithText("关闭").performClick()
        waitForIdle()
        onNodeWithTag("thread-channel-detail-sheet").assertDoesNotExist()
    }

    @Test
    fun failureShowsRetryAndTheRetryReadsAgain() = runComposeUiTest {
        val dependencies = supported(details = emptyMap())
        dependencies.forumDetailResult = Result.failure(IllegalStateException("吧资料不可用"))
        setContent { Host(dependencies) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithText("读取板块详情失败").assertExists()
        onNodeWithText("吧资料不可用").assertExists()

        dependencies.forumDetailResult = Result.success(testForumDetail)
        onNodeWithText("重试").performClick()
        waitForIdle()

        onNodeWithText("阿岛").assertExists()
        assertEquals(2, dependencies.detailRequests.size)
    }

    @Test
    fun aNullPayloadSaysUnavailableInsteadOfInventingRows() = runComposeUiTest {
        val dependencies = supported(details = emptyMap())
        setContent { Host(dependencies) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithText("暂无板块详情").assertExists()
        onNodeWithText("该来源没有返回这个板块的资料。").assertExists()
        onNodeWithText("热门主题").assertDoesNotExist()
    }

    @Test
    fun followCallsTheRealConnectorAndUpdatesTheButton() = runComposeUiTest {
        val source = testChannelSource.copy(
            supportsForumDetail = true,
            supportsChannelFollow = true,
        )
        val dependencies = FakeChannelDependencies(
            source = source,
            forumDetails = mapOf("2" to testForumDetail.copy(isFollowed = false)),
        )
        setContent { Host(dependencies) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithContentDescription("关注该板块").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("已关注该板块").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf(Triple("2", "技术版", true)), dependencies.followRequests)
        onNodeWithContentDescription("取消关注该板块").assertExists()
    }

    @Test
    fun unfollowConfirmsBeforeCallingTheConnector() = runComposeUiTest {
        val source = testChannelSource.copy(
            supportsForumDetail = true,
            supportsChannelFollow = true,
        )
        val dependencies = FakeChannelDependencies(
            source = source,
            forumDetails = mapOf("2" to testForumDetail.copy(isFollowed = true)),
        )
        setContent { Host(dependencies) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithContentDescription("取消关注该板块").performClick()
        waitForIdle()
        onNodeWithTag("thread-channel-follow-sheet").assertExists()
        onNodeWithText("确定要取消关注「技术版」吗？").assertExists()
        assertEquals(0, dependencies.followRequests.size)

        onNodeWithText("确认取消关注").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("已取消关注").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf(Triple("2", "技术版", false)), dependencies.followRequests)
    }

    @Test
    fun detailSaysWhenTheSourceCannotFollow() = runComposeUiTest {
        val dependencies = supported()
        setContent { Host(dependencies) }
        waitForIdle()
        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithText("该来源不支持关注").assertExists()
        onNodeWithContentDescription("关注该板块").assertDoesNotExist()
    }

    @Test
    fun phoneTopicsViewOwnsTheDetailAction() = runComposeUiTest {
        val dependencies = supported()
        setContent { Host(dependencies, width = 390.dp, height = 844.dp) }
        waitForIdle()

        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithContentDescription("板块详情").performClick()
        waitForIdle()

        onNodeWithTag("thread-channel-detail-sheet").assertExists()
        onNodeWithText("阿岛").assertExists()
    }
}