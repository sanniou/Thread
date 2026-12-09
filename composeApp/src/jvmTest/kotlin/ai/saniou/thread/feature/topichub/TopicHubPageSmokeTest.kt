package ai.saniou.thread.feature.topichub

import ai.saniou.thread.feature.TopicHubScreen
import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TopicHubPageSmokeTest {

    @Test
    fun realHubRendersHeaderForumsAndThreadsAndOpensThem() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies()
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreen(
                    sourceId = "tieba",
                    topicId = "hub-1",
                    topicName = "摄影",
                    dependencies = dependencies,
                    onBack = {},
                )
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("秋季摄影").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("记录城市里的秋天。").assertExists()
        onNodeWithText("摄影吧").performClick()
        waitForIdle()
        assertEquals(listOf("tieba" to "42"), dependencies.openedForums)

        onNodeWithText("街角的银杏").performClick()
        waitForIdle()
        assertEquals(listOf("tieba" to "t1"), dependencies.openedThreads)
        assertEquals(1, dependencies.loadCalls)
    }

    @Test
    fun emptyHubShowsTheHonestEmptyState() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies(result = Result.success(null))
        setContent {
            TestTheme(width = 390.dp, height = 844.dp) {
                TopicHubScreen("tieba", "gone", "", dependencies, onBack = {})
            }
        }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("话题不存在").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("连接器没有返回该话题的聚合内容。").assertExists()
    }

    @Test
    fun failedReadShowsTheConnectorMessageAndRetries() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies(
            result = Result.failure(IllegalStateException("话题接口超时")),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreen("tieba", "hub-1", "摄影", dependencies)
            }
        }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("话题接口超时").fetchSemanticsNodes().isNotEmpty()
        }
        dependencies.result = Result.success(testTopicHub)
        onNodeWithText("重试").performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("秋季摄影").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(2, dependencies.loadCalls)
    }

    @Test
    fun unsupportedSourceShowsTheCapabilityMessage() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies(
            result = Result.failure(TopicHubUnsupportedException("该来源不支持话题聚合")),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreen("nmb", "hub-1", "", dependencies)
            }
        }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("该来源不支持话题聚合").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
