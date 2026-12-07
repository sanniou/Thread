package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The toast used to have exactly one way out: its timer. A reader who wanted the
 * snackbar gone had to wait four seconds or tap an action they did not want.
 *
 * A toast is now swipeable horizontally in both directions. The proofs below inject a
 * real horizontal drag, check that a short brush is not a swipe, and check that the
 * action button still owns its click (the drag detector only claims a gesture after
 * touch slop).
 */
@OptIn(ExperimentalTestApi::class)
class ThreadToastV2Test {

    private val longDuration = 60_000L

    @Test
    fun swipingTheToastAsideDismissesIt() = runComposeUiTest {
        val state = ThreadToastHostState()
        setContent {
            ThreadV2TestTheme { ThreadToastHost(state = state) }
        }
        state.show("已保存到图库", durationMs = longDuration)
        waitForIdle()
        onNodeWithTag(ThreadToastTestTagV2).assertExists()

        onNodeWithTag(ThreadToastTestTagV2).performTouchInput {
            down(center)
            moveBy(Offset(-220f, 0f))
            up()
        }
        waitForIdle()

        assertTrue(state.toasts.isEmpty(), "swiping left must dismiss the toast")
    }

    @Test
    fun swipingTheOtherWayDismissesToo() = runComposeUiTest {
        val state = ThreadToastHostState()
        setContent {
            ThreadV2TestTheme { ThreadToastHost(state = state) }
        }
        state.show("已保存到图库", durationMs = longDuration)
        waitForIdle()

        onNodeWithTag(ThreadToastTestTagV2).performTouchInput {
            down(center)
            moveBy(Offset(220f, 0f))
            up()
        }
        waitForIdle()

        assertTrue(state.toasts.isEmpty(), "the swipe does not have one privileged side")
    }

    @Test
    fun aBrushThatNeverCrossesTheSlopLeavesTheToastAlone() = runComposeUiTest {
        val state = ThreadToastHostState()
        setContent {
            ThreadV2TestTheme { ThreadToastHost(state = state) }
        }
        state.show("已保存到图库", durationMs = longDuration)
        waitForIdle()

        onNodeWithTag(ThreadToastTestTagV2).performTouchInput {
            down(center)
            moveBy(Offset(-6f, 0f))
            up()
        }
        waitForIdle()

        assertEquals(1, state.toasts.size)
        onNodeWithTag(ThreadToastTestTagV2).assertExists()
    }

    @Test
    fun aShortSwipeBelowTheDistanceThresholdSpringsBack() = runComposeUiTest {
        val state = ThreadToastHostState()
        setContent {
            ThreadV2TestTheme { ThreadToastHost(state = state) }
        }
        state.show("已保存到图库", durationMs = longDuration)
        waitForIdle()

        // 40dp of travel clears touch slop but is less than the 96dp dismiss distance,
        // and the slow move keeps the velocity under the fling threshold.
        onNodeWithTag(ThreadToastTestTagV2).performTouchInput {
            down(center)
            moveBy(Offset(-20f, 0f))
            moveBy(Offset(-20f, 0f))
            up()
        }
        waitForIdle()

        assertEquals(1, state.toasts.size)
    }

    @Test
    fun theActionButtonStillOwnsItsClick() = runComposeUiTest {
        val state = ThreadToastHostState()
        var actions = 0
        setContent {
            ThreadV2TestTheme { ThreadToastHost(state = state) }
        }
        state.show(
            message = "已移除一条稍后读",
            actionLabel = "撤销",
            onAction = { actions += 1 },
            durationMs = longDuration,
        )
        waitForIdle()

        onNodeWithText("撤销").performClick()
        waitForIdle()

        assertEquals(1, actions)
        assertTrue(state.toasts.isEmpty(), "the action closes its own toast")
    }
}
