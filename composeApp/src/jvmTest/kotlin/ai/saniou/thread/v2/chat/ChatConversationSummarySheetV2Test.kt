package ai.saniou.thread.v2.chat

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Entry-point gating and the four sheet states, rendered from real state objects.
 *
 * The rule under test is the one that keeps a dead button off screen: a source whose connector
 * does not claim the plugin renders no AI-summary affordance at all — not a disabled one.
 */
@OptIn(ExperimentalTestApi::class)
class ChatConversationSummarySheetV2Test {

    @Composable
    private fun Host(
        initial: ChatConversationStateV2,
        events: MutableList<ChatConversationEventV2> = mutableListOf(),
    ) {
        var state by remember { mutableStateOf(initial) }
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            ChatConversationPaneV2(
                state = state,
                onEvent = { event ->
                    events += event
                    state = ChatConversationReducerV2.reduce(state, event).state
                },
                onBack = {},
            )
        }
    }

    @Test
    fun theEntryPointIsHiddenWhenTheSourceHasNoPlugin() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        setContent { Host(testChatConversationState()) }
        waitForIdle()

        onNodeWithTag(AI_SUMMARY_BUTTON_TAG).assertDoesNotExist()
        onNodeWithTag(AI_SUMMARY_SHEET_TAG).assertDoesNotExist()
    }

    @Test
    fun theEntryPointOpensTheSheetWhenTheSourceHasThePlugin() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        setContent {
            Host(testChatConversationState().copy(aiSummarySupported = true))
        }
        waitForIdle()

        onNodeWithTag(AI_SUMMARY_BUTTON_TAG).assertExists()
        onNodeWithTag(AI_SUMMARY_SHEET_TAG).assertDoesNotExist()

        onNodeWithTag(AI_SUMMARY_BUTTON_TAG).performClick()
        waitForIdle()

        onNodeWithTag(AI_SUMMARY_SHEET_TAG).assertExists()
        // The default window is one day and every accepted window is offered.
        onNodeWithText("24 小时").assertExists()
        onNodeWithText("168 小时").assertExists()
    }

    @Test
    fun generatingShowsTheSpinnerAndDisablesTheButton() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        val events = mutableListOf<ChatConversationEventV2>()
        setContent {
            Host(
                testChatConversationState().copy(
                    aiSummarySupported = true,
                    summaryOpen = true,
                    summaryRunning = true,
                ),
                events,
            )
        }
        waitForIdle()

        onNodeWithTag(AI_SUMMARY_GENERATE_TAG).assertIsNotEnabled()
        onNodeWithText("正在生成总结，请稍候…").assertExists()
        assertTrue(
            events.none { it == ChatConversationEventV2.GenerateSummary },
            "rendering a running state never fires a request",
        )
    }

    @Test
    fun aReadySummaryRendersSelectableTextAndACopyAction() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        val events = mutableListOf<ChatConversationEventV2>()
        setContent {
            Host(
                testChatConversationState().copy(
                    aiSummarySupported = true,
                    summaryOpen = true,
                    summaryText = "大家主要讨论了发布节奏与回滚预案。",
                ),
                events,
            )
        }
        waitForIdle()

        onNodeWithTag(AI_SUMMARY_BODY_TAG).assertExists()
        onNodeWithText("大家主要讨论了发布节奏与回滚预案。").assertExists()
        onNodeWithTag(AI_SUMMARY_COPY_TAG).performClick()
        waitForIdle()

        assertTrue(
            events.contains(ChatConversationEventV2.CopySummary),
            "copy forwards the real intent, was: $events",
        )
    }

    @Test
    fun anErrorShowsTheServerMessageAndRetries() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        val events = mutableListOf<ChatConversationEventV2>()
        setContent {
            Host(
                testChatConversationState().copy(
                    aiSummarySupported = true,
                    summaryOpen = true,
                    summaryError = "该站点未启用 discourse-ai 总结（HTTP 404）",
                ),
                events,
            )
        }
        waitForIdle()

        onNodeWithText("生成总结失败").assertExists()
        onNodeWithText("该站点未启用 discourse-ai 总结（HTTP 404）").assertExists()
        onNodeWithText("重试").performClick()
        waitForIdle()

        assertTrue(
            events.contains(ChatConversationEventV2.GenerateSummary),
            "retry re-runs the same window, was: $events",
        )
    }

    @Test
    fun changingTheWindowInvalidatesTheVisibleSummary() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        setContent {
            Host(
                testChatConversationState().copy(
                    aiSummarySupported = true,
                    summaryOpen = true,
                    summarySinceHours = 24,
                    summaryText = "24 小时的总结",
                ),
            )
        }
        waitForIdle()
        onNodeWithText("24 小时的总结").assertExists()

        onNodeWithText("1 小时").performClick()
        waitForIdle()

        onNodeWithText("24 小时的总结").assertDoesNotExist()
    }
}
