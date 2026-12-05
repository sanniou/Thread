package ai.saniou.thread.v2.chat

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Store-level summary orchestration: the effect really calls the port, a late answer for a
 * disposed page is dropped, and a source without the plugin never sends a request.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatConversationSummaryStoreV2Test {

    private fun createStore(
        dependencies: FakeChatConversationDependencies,
        scope: kotlinx.coroutines.CoroutineScope,
        aiSummarySupported: Boolean = dependencies.supportsAiSummary,
    ): ChatConversationStoreV2 = ChatConversationStoreV2(
        dependencies = dependencies,
        scope = scope,
        initialState = ChatConversationStateV2(
            sourceId = "discourse",
            channelId = "42",
            sourceName = "Discourse",
            phase = ChatConversationPhaseV2.Ready,
            aiSummarySupported = aiSummarySupported,
        ),
    )

    @Test
    fun generatingCallsThePortWithTheSelectedWindowAndStoresTheAnswer() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsAiSummary = true,
            summaryResult = Result.success("频道在讨论发布节奏。"),
        )
        val store = createStore(dependencies, this)

        store.dispatch(ChatConversationEventV2.SummarySinceChanged(6))
        store.dispatch(ChatConversationEventV2.GenerateSummary)
        assertTrue(store.state.value.summaryRunning)
        advanceUntilIdle()

        assertEquals(listOf("42" to 6), dependencies.summaryCalls)
        assertFalse(store.state.value.summaryRunning)
        assertEquals("频道在讨论发布节奏。", store.state.value.summaryText)
        assertNull(store.state.value.summaryError)
        store.stop()
    }

    @Test
    fun aFailedRequestKeepsThePortsOwnMessage() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsAiSummary = true,
            summaryResult = Result.failure(
                IllegalStateException("该站点未启用 discourse-ai 总结（HTTP 404）"),
            ),
        )
        val store = createStore(dependencies, this)

        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()

        assertFalse(store.state.value.summaryRunning)
        assertEquals(
            "该站点未启用 discourse-ai 总结（HTTP 404）",
            store.state.value.summaryError,
        )
        assertNull(store.state.value.summaryText)
        store.stop()
    }

    @Test
    fun aPortThatCannotSummarizeNeverSendsARequest() = runTest {
        val dependencies = FakeChatConversationDependencies(supportsAiSummary = false)
        val store = createStore(dependencies, this)

        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()

        assertTrue(dependencies.summaryCalls.isEmpty())
        assertFalse(store.state.value.summaryRunning)
        store.stop()
    }

    @Test
    fun theControllerRefusesTheRequestEvenWhenTheStateFlagLies() = runTest {
        // The state flag mirrors the connector, but the controller must not trust it alone:
        // a mismatch is reported as a failure instead of hitting a port that cannot answer.
        val dependencies = FakeChatConversationDependencies(supportsAiSummary = false)
        val store = createStore(dependencies, this, aiSummarySupported = true)

        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()

        assertTrue(dependencies.summaryCalls.isEmpty())
        assertFalse(store.state.value.summaryRunning)
        assertEquals("该来源未启用 AI 总结", store.state.value.summaryError)
        store.stop()
    }

    @Test
    fun retryAfterAFailureRunsAgainForTheSameWindow() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsAiSummary = true,
            summaryResult = Result.failure(IllegalStateException("网络错误")),
        )
        val store = createStore(dependencies, this)

        store.dispatch(ChatConversationEventV2.SummarySinceChanged(1))
        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()
        assertEquals("网络错误", store.state.value.summaryError)

        dependencies.summaryResult = Result.success("重新生成的总结")
        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()

        assertEquals(listOf("42" to 1, "42" to 1), dependencies.summaryCalls)
        assertEquals("重新生成的总结", store.state.value.summaryText)
        assertNull(store.state.value.summaryError)
        store.stop()
    }

    @Test
    fun aStoppedStoreDropsTheLateAnswer() = runTest {
        val dependencies = FakeChatConversationDependencies(supportsAiSummary = true)
        val store = createStore(dependencies, this)

        store.dispatch(ChatConversationEventV2.GenerateSummary)
        // The request has not started yet when the page goes away.
        store.stop()
        advanceUntilIdle()

        assertTrue(dependencies.summaryCalls.isEmpty(), "a disposed page sends nothing")
        assertNull(store.state.value.summaryText)
    }
}
