package ai.saniou.thread.v2.topichub

import ai.saniou.thread.v2.TopicHubScreenV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TopicHubPageV2SmokeTest {

    @Test
    fun realHubRendersHeaderForumsAndThreadsAndOpensThem() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreenV2(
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
            V2TestTheme(width = 390.dp, height = 844.dp) {
                TopicHubScreenV2("tieba", "gone", "", dependencies, onBack = {})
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
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreenV2("tieba", "hub-1", "摄影", dependencies)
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
            result = Result.failure(TopicHubUnsupportedExceptionV2("该来源不支持话题聚合")),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreenV2("nmb", "hub-1", "", dependencies)
            }
        }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("该来源不支持话题聚合").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
