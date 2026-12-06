package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.inboxItem
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class InboxQuickPanelV2Test {

    private fun state(): InboxStateV2 = InboxStateV2(
        items = (1..8).map { index ->
            inboxItem(
                id = "q$index",
                kind = if (index == 1) InboxKind.MENTION else InboxKind.REPLY,
                title = "通知 $index",
                timeLabel = "${index} 分钟前",
                read = index > 3,
                dayBucket = InboxDayBucketV2.Today,
            )
        },
        phase = InboxLoadPhaseV2.Ready,
        counts = InboxFilterCounts(all = 8, unread = 3, mentions = 1),
        totalCount = 8,
    )

    @Test
    fun panelShowsTheRealRecentRowsAndRunsItsActions() = runComposeUiTest {
        var dismissed = 0
        var viewAll = 0
        var opened: String? = null
        val events = mutableListOf<InboxEventV2>()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                InboxQuickPanelV2(
                    state = state(),
                    onEvent = { events += it },
                    onDismiss = { dismissed += 1 },
                    onViewAll = { viewAll += 1 },
                    onOpenItem = { opened = it.id },
                )
            }
        }
        waitForIdle()

        onNodeWithText("通知").assertIsDisplayed()
        onNodeWithText("3 条未读").assertExists()
        onNodeWithTag("inbox-quick-row:q1").assertExists()
        onNodeWithTag("inbox-quick-row:q8").assertExists()

        onNodeWithText("查看全部").performClick()
        assertEquals(1, viewAll)

        onNodeWithText("全部已读").performClick()
        assertEquals(1, events.filterIsInstance<InboxEventV2.MarkAllRead>().size)

        onNodeWithTag("inbox-quick-row:q1").performClick()
        assertEquals("q1", opened)
        // The unread row click also asks for the real read write.
        assertEquals(
            listOf("q1"),
            events.filterIsInstance<InboxEventV2.MarkRead>().map { it.id },
        )

        onNodeWithTag(INBOX_QUICK_PANEL_TAG).requestFocus()
        onNodeWithTag(INBOX_QUICK_PANEL_TAG).performKeyInput { pressKey(Key.Escape) }
        assertEquals(1, dismissed)
    }

    @Test
    fun theBellReportsTheRealUnreadCount() = runComposeUiTest {
        var clicks = 0
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                InboxBellV2(unread = 3, onClick = { clicks += 1 })
            }
        }
        waitForIdle()

        onNodeWithContentDescription("通知，3 条未读").assertExists()
        onNodeWithContentDescription("通知，3 条未读").performClick()
        assertEquals(1, clicks)
    }
}
