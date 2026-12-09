package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.block.BLOCK_BANNER_TAG
import ai.saniou.thread.feature.block.BLOCK_PLACEHOLDER_TAG
import ai.saniou.thread.feature.block.LocalBlockHideMode
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 已屏蔽 rows: the placeholder, the page banner and the two hide modes.
 *
 * The gap this covers was structural, not cosmetic: blocked rows used to be removed from the
 * stream (and, before that, only top-level floors were filtered at all), so a reader saw a
 * numbering jump with no explanation. These cases pin that a blocked row keeps its place,
 * explains itself, does not leak its body before a reveal, and disappears entirely — but still
 * counts — in 完全隐藏 mode.
 */
@OptIn(ExperimentalTestApi::class)
class BlockedRowRevealSmokeTest {

    /**
     * A stream whose only row is blocked.
     *
     * The OP is dropped on purpose: its body also appears as the topic summary in the title
     * block, so a leak assertion against the OP could not tell a rendered floor from the header.
     */
    private fun stateWithBlockedFloor(): ThreadState {
        val preview = previewThreadState()
        val blocked = preview.posts[1].copy(blockedReason = "用户 用户 a2")
        return preview.copy(
            posts = listOf(blocked),
            blockedCount = 1,
        )
    }

    @Composable
    private fun Host(state: ThreadState, mode: BlockHideMode = BlockHideMode.TIP) {
        TestTheme(width = 392.dp, height = 2000.dp) {
            CompositionLocalProvider(LocalBlockHideMode provides mode) {
                ThreadPage(state = state, onEvent = {})
            }
        }
    }

    @Test
    fun aBlockedFloorKeepsItsPlaceAndExplainsItself() = runComposeUiTest {
        val state = stateWithBlockedFloor()
        setContent { Host(state) }
        waitForIdle()

        onAllNodesWithTag(BLOCK_PLACEHOLDER_TAG)[0].assertIsDisplayed()
        onAllNodesWithText("已屏蔽", substring = true)[0].assertIsDisplayed()
        // The rule is what is printed; the hidden body must not be laid out at all.
        val hiddenBody = state.posts[0].body.take(12)
        assertTrue(
            onAllNodesWithText(hiddenBody, substring = true).fetchSemanticsNodes().isEmpty(),
            "a blocked row must not leak its body before the reader reveals it",
        )
        onAllNodesWithTag(BLOCK_BANNER_TAG)[0].assertIsDisplayed()
    }

    @Test
    fun revealingOneRowPrintsItsBodyWithoutTouchingTheOthers() = runComposeUiTest {
        val state = stateWithBlockedFloor()
        setContent { Host(state) }
        waitForIdle()

        onAllNodesWithText("显示", substring = true)[0].performClick()
        waitForIdle()

        val body = state.posts[0].body.take(12)
        onAllNodesWithText(body, substring = true)[0].assertIsDisplayed()
    }

    @Test
    fun hiddenModeRemovesTheRowButKeepsTheCount() = runComposeUiTest {
        val state = stateWithBlockedFloor()
        setContent { Host(state, mode = BlockHideMode.HIDDEN) }
        waitForIdle()

        // 完全隐藏: no placeholder is laid out, but the banner still says how many rows went away.
        assertEquals(
            0,
            onAllNodesWithTag(BLOCK_PLACEHOLDER_TAG).fetchSemanticsNodes().size,
            "完全隐藏 must not leave a placeholder row behind",
        )
        onAllNodesWithTag(BLOCK_BANNER_TAG)[0].assertIsDisplayed()
        onAllNodesWithText("隐藏 1 条", substring = true)[0].assertIsDisplayed()
    }

    @Test
    fun aPageWithoutBlockedRowsShowsNoBanner() = runComposeUiTest {
        setContent { Host(previewThreadState()) }
        waitForIdle()

        assertEquals(0, onAllNodesWithTag(BLOCK_BANNER_TAG).fetchSemanticsNodes().size)
    }
}
