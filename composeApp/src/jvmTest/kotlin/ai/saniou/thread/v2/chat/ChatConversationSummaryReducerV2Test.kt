package ai.saniou.thread.v2.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure summary transitions: idle → running → ready/error, retry, and the rule that a window change
 * invalidates a summary that was produced for a different window.
 */
class ChatConversationSummaryReducerV2Test {

    private fun supported(
        sinceHours: Int = DEFAULT_SUMMARY_SINCE_HOURS,
    ): ChatConversationStateV2 = testChatConversationState().copy(
        aiSummarySupported = true,
        summarySinceHours = sinceHours,
    )

    @Test
    fun theEntryPointIsInertForSourcesWithoutThePlugin() {
        val state = testChatConversationState()

        val reduction = ChatConversationReducerV2.reduce(
            state,
            ChatConversationEventV2.ToggleSummary,
        )

        assertFalse(reduction.state.summaryOpen)
        assertTrue(reduction.effects.isEmpty())
        assertEquals(
            reduction.state,
            ChatConversationReducerV2.reduce(
                reduction.state,
                ChatConversationEventV2.GenerateSummary,
            ).state,
            "generate must be a no-op when the plugin is absent",
        )
    }

    @Test
    fun togglingOpensTheSheetAndClosesTheOtherPanels() {
        val state = supported().copy(threadPanelOpen = true, pinsOpen = true)

        val opened = ChatConversationReducerV2.reduce(
            state,
            ChatConversationEventV2.ToggleSummary,
        ).state

        assertTrue(opened.summaryOpen)
        assertFalse(opened.threadPanelOpen)
        assertFalse(opened.pinsOpen)

        val closed = ChatConversationReducerV2.reduce(
            opened,
            ChatConversationEventV2.ToggleSummary,
        ).state
        assertFalse(closed.summaryOpen)
    }

    @Test
    fun generateMovesIdleToRunningAndRequestsTheSelectedWindow() {
        val state = supported(sinceHours = 6)

        val reduction = ChatConversationReducerV2.reduce(
            state,
            ChatConversationEventV2.GenerateSummary,
        )

        assertTrue(reduction.state.summaryRunning)
        assertTrue(reduction.state.summaryOpen)
        assertNull(reduction.state.summaryText)
        assertEquals(
            listOf(ChatConversationEffectV2.SummarizeChannel(6)),
            reduction.effects,
        )
    }

    @Test
    fun aSecondGenerateIsIgnoredWhileOneIsRunning() {
        val running = supported().copy(summaryRunning = true)

        val reduction = ChatConversationReducerV2.reduce(
            running,
            ChatConversationEventV2.GenerateSummary,
        )

        assertEquals(running, reduction.state)
        assertTrue(reduction.effects.isEmpty(), "the server is rate-limited; never queue a run")
    }

    @Test
    fun aLoadedSummaryEndsTheRun() {
        val running = supported().copy(summaryRunning = true)

        val state = ChatConversationReducerV2.reduce(
            running,
            ChatConversationEventV2.SummaryLoaded("  大家主要讨论了发布节奏。  "),
        ).state

        assertFalse(state.summaryRunning)
        assertEquals("大家主要讨论了发布节奏。", state.summaryText)
        assertNull(state.summaryError)
        assertTrue(state.hasSummary)
    }

    @Test
    fun anEmptySummaryIsRecordedAsAnError() {
        val running = supported().copy(summaryRunning = true)

        val state = ChatConversationReducerV2.reduce(
            running,
            ChatConversationEventV2.SummaryLoaded("   "),
        ).state

        assertFalse(state.summaryRunning)
        assertNull(state.summaryText)
        assertEquals("总结接口没有返回内容", state.summaryError)
    }

    @Test
    fun aFailedRunKeepsTheServerMessageAndOffersRetry() {
        val running = supported().copy(summaryRunning = true, summaryText = null)

        val failed = ChatConversationReducerV2.reduce(
            running,
            ChatConversationEventV2.SummaryFailed("该站点未启用 discourse-ai 总结（HTTP 404）"),
        ).state

        assertFalse(failed.summaryRunning)
        assertEquals("该站点未启用 discourse-ai 总结（HTTP 404）", failed.summaryError)
        assertNull(failed.summaryText)

        val retried = ChatConversationReducerV2.reduce(
            failed,
            ChatConversationEventV2.GenerateSummary,
        )
        assertTrue(retried.state.summaryRunning)
        assertNull(retried.state.summaryError, "a retry clears the previous error")
        assertEquals(
            listOf(ChatConversationEffectV2.SummarizeChannel(DEFAULT_SUMMARY_SINCE_HOURS)),
            retried.effects,
        )
    }

    @Test
    fun changingTheWindowDropsTheSummaryThatBelongedToTheOldOne() {
        val ready = supported(sinceHours = 24).copy(
            summaryText = "24 小时的总结",
            summaryOpen = true,
        )

        val changed = ChatConversationReducerV2.reduce(
            ready,
            ChatConversationEventV2.SummarySinceChanged(1),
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
            ChatConversationReducerV2.reduce(
                ready,
                ChatConversationEventV2.SummarySinceChanged(5),
            ).state,
        )
        assertEquals(
            ready,
            ChatConversationReducerV2.reduce(
                ready,
                ChatConversationEventV2.SummarySinceChanged(24),
            ).state,
        )
    }

    @Test
    fun theWindowCannotChangeMidRun() {
        val running = supported(sinceHours = 24).copy(summaryRunning = true)

        val state = ChatConversationReducerV2.reduce(
            running,
            ChatConversationEventV2.SummarySinceChanged(1),
        ).state

        assertEquals(24, state.summarySinceHours, "a late answer would land under the wrong window")
        assertTrue(state.summaryRunning)
    }

    @Test
    fun copySendsTheSummaryTextAndReportsItsOwnBanner() {
        val ready = supported().copy(summaryText = "总结正文")

        val reduction = ChatConversationReducerV2.reduce(
            ready,
            ChatConversationEventV2.CopySummary,
        )

        assertEquals(
            listOf(ChatConversationEffectV2.CopyText("总结正文", fromSummary = true)),
            reduction.effects,
        )
        val copied = ChatConversationReducerV2.reduce(
            reduction.state,
            ChatConversationEventV2.SummaryCopied,
        ).state
        assertEquals("已复制总结", copied.bannerMessage)
        assertFalse(copied.bannerIsError)
    }

    @Test
    fun copyingWithNoSummaryDoesNothing() {
        val reduction = ChatConversationReducerV2.reduce(
            supported(),
            ChatConversationEventV2.CopySummary,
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
