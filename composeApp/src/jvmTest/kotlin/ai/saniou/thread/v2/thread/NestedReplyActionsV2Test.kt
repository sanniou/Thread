package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Sub-post actions behind a long press / context click.
 *
 * The reference gives a 楼中楼 row its own anchored menu (回复 / 复制 / 打开,
 * `docs/reference/feature-matrix.md:950`), not a second click surface: a tap on the row keeps
 * loading the server page, while press-and-hold and right-click open that menu. These tests pin
 * both pointer paths, the event each item dispatches, and the honest absence of 打开 when the
 * surface has neither a sheet nor another page to read.
 */
@OptIn(ExperimentalTestApi::class)
class NestedReplyActionsV2Test {

    private fun stateWithParent(
        nestedTotal: Int = 40,
        nestedPages: Map<String, NestedRepliesStateV2> = emptyMap(),
        replies: List<ThreadNestedReplyV2> = listOf(
            ThreadNestedReplyV2("p0", "预览用户", "预览楼中楼 0"),
            ThreadNestedReplyV2("p1", "预览用户", "预览楼中楼 1"),
        ),
    ): ThreadStateV2 {
        val base = previewThreadState(PreviewTiebaCapabilities)
        val parent = base.posts.first().copy(
            id = "r-nested",
            kind = PostKindV2.Reply,
            floor = 7,
            body = "楼中楼测试",
            images = emptyList(),
            quote = null,
            poll = null,
            media = emptyList(),
            nestedTotal = nestedTotal,
            nestedTotalKnown = true,
            nestedReplies = replies,
        )
        return base.copy(posts = listOf(parent), nestedPages = nestedPages)
    }

    @Composable
    private fun Host(state: ThreadStateV2, events: MutableList<ThreadEventV2>) {
        V2TestTheme(width = 900.dp, height = 1400.dp) {
            Box(Modifier.fillMaxSize()) {
                ThreadPageV2(state = state, onEvent = { events += it })
            }
        }
    }

    @Test
    fun pressingAndHoldingASubPostOpensItsMenuAndCopiesTheServerBody() = runComposeUiTest {
        // No reading port on this host: the preview can still load the server page, so 打开
        // falls back to that read while 回复 / 复制 are always available.
        val events = mutableListOf<ThreadEventV2>()
        setContent { Host(stateWithParent(), events) }
        waitForIdle()

        onNodeWithText("预览楼中楼 0").performTouchInput { longClick() }
        waitForIdle()

        onNodeWithText("复制").assertIsDisplayed()
        onNodeWithText("打开").assertIsDisplayed()
        onNodeWithText("复制").performClick()
        waitForIdle()

        assertEquals(
            listOf<ThreadEventV2>(ThreadEventV2.CopyNestedReplyText("r-nested", "p0")),
            events,
        )
    }

    @Test
    fun tappingTheRowStillLoadsTheServerPage() = runComposeUiTest {
        // The long-press detector now owns the row tap as well; a plain tap must keep the
        // pre-existing behaviour (load the next server page), not open the menu.
        val events = mutableListOf<ThreadEventV2>()
        setContent { Host(stateWithParent(), events) }
        waitForIdle()

        onNodeWithText("预览楼中楼 0").performTouchInput { click() }
        waitForIdle()

        assertEquals(listOf<ThreadEventV2>(ThreadEventV2.LoadNestedReplies("r-nested")), events)
        onNodeWithText("复制").assertDoesNotExist()
    }

    @Test
    fun theSameMenuOpensFromAContextClick() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        setContent { Host(stateWithParent(), events) }
        waitForIdle()

        onNodeWithText("预览楼中楼 1").performMouseInput { rightClick() }
        waitForIdle()

        // The menu names the row it was opened on, not the first row in the block.
        onNodeWithText("打开").assertIsDisplayed().performClick()
        waitForIdle()

        assertTrue(events.any { it == ThreadEventV2.LoadNestedReplies("r-nested") })
    }

    @Test
    fun aLoadedPageWithoutAnotherPageHasNoOpenEntry() = runComposeUiTest {
        // The page is complete (no cursor) and this host has no sheet, so 打开 would have
        // nothing to read: the menu keeps 回复 / 复制 and drops the dead entry.
        val events = mutableListOf<ThreadEventV2>()
        val state = stateWithParent(
            nestedPages = mapOf(
                "r-nested" to NestedRepliesStateV2(
                    replies = listOf(ThreadNestedReplyV2("s1", "服务端用户", "服务端楼中楼一")),
                    nextCursor = null,
                ),
            ),
        )
        setContent { Host(state, events) }
        waitForIdle()

        onNodeWithText("服务端楼中楼一").performTouchInput { longClick() }
        waitForIdle()

        onNodeWithText("复制").assertIsDisplayed()
        onNodeWithText("打开").assertDoesNotExist()
    }

    @Test
    fun aBlockedSubPostOffersNoMenuAtAll() = runComposeUiTest {
        // The body is hidden behind the placeholder, so copying or opening it must not be
        // reachable: the trigger itself is absent until the reader reveals the row.
        val state = stateWithParent(
            replies = listOf(
                ThreadNestedReplyV2(
                    "b1",
                    "屏蔽用户",
                    "不该被复制的内容",
                    blockedReason = "关键词 spam",
                ),
            ),
        )
        setContent { Host(state, mutableListOf()) }
        waitForIdle()

        onNodeWithText("已屏蔽的楼中楼").assertIsDisplayed()
        onNodeWithTag(nestedReplyMenuTagV2("b1")).assertDoesNotExist()
    }
}
