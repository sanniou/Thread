package ai.saniou.thread.feature.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure summary transitions: idle → running → ready/error, retry, and the rule that a window change
 * invalidates a summary that was produced for a different window.
 */
class ChatConversationSummaryReducerTest {

    private fun supported(
        sinceHours: Int = DEFAULT_SUMMARY_SINCE_HOURS,
    ): ChatConversationState = testChatConversationState().copy(
        aiSummarySupported = true,
        summarySinceHours = sinceHours,
    )

    @Test
    fun theEntryPointIsInertForSourcesWithoutThePlugin() {
        val state = testChatConversationState()

        val reduction = ChatConversationReducer.reduce(
            state,
            ChatConversationEvent.ToggleSummary,
        )

        assertFalse(reduction.state.summaryOpen)
        assertTrue(reduction.effects.isEmpty())
        assertEquals(
            reduction.state,
            ChatConversationReducer.reduce(
                reduction.state,
                ChatConversationEvent.GenerateSummary,
            ).state,
            "generate must be a no-op when the plugin is absent",
        )
    }

    @Test
    fun togglingOpensTheSheetAndClosesTheOtherPanels() {
        val state = supported().copy(threadPanelOpen = true, pinsOpen = true)

        val opened = ChatConversationReducer.reduce(
            state,
            ChatConversationEvent.ToggleSummary,
        ).state

        assertTrue(opened.summaryOpen)
        assertFalse(opened.threadPanelOpen)
        assertFalse(opened.pinsOpen)

        val closed = ChatConversationReducer.reduce(
            opened,
            ChatConversationEvent.ToggleSummary,
        ).state
        assertFalse(closed.summaryOpen)
    }

    @Test
    fun generateMovesIdleToRunningAndRequestsTheSelectedWindow() {
        val state = supported(sinceHours = 6)

        val reduction = ChatConversationReducer.reduce(
            state,
            ChatConversationEvent.GenerateSummary,
        )

        assertTrue(reduction.state.summaryRunning)
        assertTrue(reduction.state.summaryOpen)
        assertNull(reduction.state.summaryText)
        assertEquals(
            listOf(ChatConversationEffect.SummarizeChannel(6)),
            reduction.effects,
        )
    }

    @Test
    fun aSecondGenerateIsIgnoredWhileOneIsRunning() {
        val running = supported().copy(summaryRunning = true)

        val reduction = ChatConversationReducer.reduce(
            running,
            ChatConversationEvent.GenerateSummary,
        )

        assertEquals(running, reduction.state)
        assertTrue(reduction.effects.isEmpty(), "the server is rate-limited; never queue a run")
    }

    @Test
    fun aLoadedSummaryEndsTheRun() {
        val running = supported().copy(summaryRunning = true)

        val state = ChatConversationReducer.reduce(
            running,
            ChatConversationEvent.SummaryLoaded("  大家主要讨论了发布节奏。  "),
        ).state

        assertFalse(state.summaryRunning)
        assertEquals("大家主要讨论了发布节奏。", state.summaryText)
        assertNull(state.summaryError)
        assertTrue(state.hasSummary)
    }

    @Test
    fun anEmptySummaryIsRecordedAsAnError() {
        val running = supported().copy(summaryRunning = true)

        val state = ChatConversationReducer.reduce(
            running,
            ChatConversationEvent.SummaryLoaded("   "),
        ).state

        assertFalse(state.summaryRunning)
        assertNull(state.summaryText)
        assertEquals("总结接口没有返回内容", state.summaryError)
    }

    @Test
    fun aFailedRunKeepsTheServerMessageAndOffersRetry() {
        val running = supported().copy(summaryRunning = true, summaryText = null)

        val failed = ChatConversationReducer.reduce(
            running,
            ChatConversationEvent.SummaryFailed("该站点未启用 discourse-ai 总结（HTTP 404）"),
        ).state

        assertFalse(failed.summaryRunning)
        assertEquals("该站点未启用 discourse-ai 总结（HTTP 404）", failed.summaryError)
        assertNull(failed.summaryText)

        val retried = ChatConversationReducer.reduce(
            failed,
            ChatConversationEvent.GenerateSummary,
        )
        assertTrue(retried.state.summaryRunning)
        assertNull(retried.state.summaryError, "a retry clears the previous error")
        assertEquals(
            listOf(ChatConversationEffect.SummarizeChannel(DEFAULT_SUMMARY_SINCE_HOURS)),
            retried.effects,
        )
    }

    @Test
    fun changingTheWindowDropsTheSummaryThatBelongedToTheOldOne() {
        val ready = supported(sinceHours = 24).copy(
            summaryText = "24 小时的总结",
            summaryOpen = true,
        )

        val changed = ChatConversationReducer.reduce(
            ready,
            ChatConversationEvent.SummarySinceChanged(1),
        ).state

        assertEquals(1, changed.summarySinceHours)
        assertNull(changed.summaryText, "a 24h summary must not sit under a 1h label")
        assertNull(changed.summaryError)
        assertFalse(changed.hasSummary)
    }

    @Test
    fun anInvalidOrUnchangedWindowIsIgnored() {
        val ready = supported(sinceHours = 24).copy(summaryText = "24 小时的总结")

        assertEquals(
            ready,
            ChatConversationReducer.reduce(
                ready,
                ChatConversationEvent.SummarySinceChanged(5),
            ).state,
        )
        assertEquals(
            ready,
            ChatConversationReducer.reduce(
                ready,
                ChatConversationEvent.SummarySinceChanged(24),
            ).state,
        )
    }

    @Test
    fun theWindowCannotChangeMidRun() {
        val running = supported(sinceHours = 24).copy(summaryRunning = true)

        val state = ChatConversationReducer.reduce(
            running,
            ChatConversationEvent.SummarySinceChanged(1),
        ).state

        assertEquals(24, state.summarySinceHours, "a late answer would land under the wrong window")
        assertTrue(state.summaryRunning)
    }

    @Test
    fun copySendsTheSummaryTextAndReportsItsOwnBanner() {
        val ready = supported().copy(summaryText = "总结正文")

        val reduction = ChatConversationReducer.reduce(
            ready,
            ChatConversationEvent.CopySummary,
        )

        assertEquals(
            listOf(ChatConversationEffect.CopyText("总结正文", fromSummary = true)),
            reduction.effects,
        )
        val copied = ChatConversationReducer.reduce(
            reduction.state,
            ChatConversationEvent.SummaryCopied,
        ).state
        assertEquals("已复制总结", copied.bannerMessage)
        assertFalse(copied.bannerIsError)
    }

    @Test
    fun copyingWithNoSummaryDoesNothing() {
        val reduction = ChatConversationReducer.reduce(
            supported(),
            ChatConversationEvent.CopySummary,
        )

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun everyAcceptedWindowIsRepresentable() {
        CHAT_SUMMARY_SINCE_HOURS.forEach { hours ->
            val state = supported().copy(summarySinceHours = hours)
            assertEquals(hours, state.summarySinceHours)
        }
        assertEquals(listOf(1, 3, 6, 12, 24, 72, 168), CHAT_SUMMARY_SINCE_HOURS)
    }
}
