package ai.saniou.thread.v2.readlater

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 稍后读 bubble was a click-only badge pinned to the bottom-right corner.
 *
 * These tests inject real pointer gestures into a desktop-sized window and assert the
 * four things the row asks for: a click without movement still opens the queue, a drag
 * moves the bubble inside the window, a release snaps it to the nearer horizontal edge,
 * and the placement the store was given is where the next composition puts the bubble.
 */
@OptIn(ExperimentalTestApi::class)
class ReadLaterBubbleV2Test {

    private val window = Size(1280f, 800f)

    @androidx.compose.runtime.Composable
    private fun BubbleHost(
        store: ReadLaterBubblePlacementStoreV2,
        onClick: () -> Unit = {},
    ) {
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                ReadLaterBubbleV2(
                    count = 3,
                    visible = true,
                    onClick = onClick,
                    placementStore = store,
                )
            }
        }
    }

    @Test
    fun aClickWithoutMovementStillOpensTheQueue() = runSkikoComposeUiTest(size = window) {
        var opened = 0
        setContent { BubbleHost(store = InMemoryReadLaterBubblePlacementStoreV2(), onClick = { opened += 1 }) }
        waitForIdle()

        onNodeWithTag(READ_LATER_BUBBLE_TAG).performClick()
        waitForIdle()

        assertEquals(1, opened, "a bubble that is draggable must still be clickable")
    }

    @Test
    fun draggingMovesTheBubbleAndDoesNotOpenTheQueue() = runSkikoComposeUiTest(size = window) {
        var opened = 0
        val store = InMemoryReadLaterBubblePlacementStoreV2()
        setContent { BubbleHost(store = store, onClick = { opened += 1 }) }
        waitForIdle()
        val before = onNodeWithTag(READ_LATER_BUBBLE_TAG).getBoundsInRoot()

        onNodeWithTag(READ_LATER_BUBBLE_TAG).performTouchInput {
            down(center)
            moveBy(Offset(-500f, -80f))
            moveBy(Offset(-500f, -80f))
            up()
        }
        waitForIdle()

        val after = onNodeWithTag(READ_LATER_BUBBLE_TAG).getBoundsInRoot()
        assertTrue(after.left.value < before.left.value - 100f, "the bubble did not move left")
        assertTrue(after.top.value < before.top.value - 40f, "the bubble did not move up")
        assertEquals(0, opened, "a drag must not count as a click")

        // Released past the middle of the window: snapped to the left margin
        // (spacing.s4 = 12dp on this theme).
        assertEquals(12f, after.left.value, 1.5f)
        assertTrue(store.read().isAtLeftEdge, "the snap was not persisted")
    }

    @Test
    fun aShortDragReturnsToTheRightEdge() = runSkikoComposeUiTest(size = window) {
        val store = InMemoryReadLaterBubblePlacementStoreV2()
        setContent { BubbleHost(store = store) }
        waitForIdle()

        onNodeWithTag(READ_LATER_BUBBLE_TAG).performTouchInput {
            down(center)
            moveBy(Offset(-120f, 0f))
            up()
        }
        waitForIdle()

        val settled = onNodeWithTag(READ_LATER_BUBBLE_TAG).getBoundsInRoot()
        // Released before the middle: back to the right edge (window - spacing.s4).
        assertEquals(1268f, settled.right.value, 1.5f)
        assertEquals(ReadLaterBubblePlacementV2.Default, store.read())
    }

    @Test
    fun aMouseDragMovesAndSnapsLikeATouchDrag() = runSkikoComposeUiTest(size = window) {
        val store = InMemoryReadLaterBubblePlacementStoreV2()
        setContent { BubbleHost(store = store) }
        waitForIdle()

        // Desktop matters here too: press, drag, release with the mouse.
        onNodeWithTag(READ_LATER_BUBBLE_TAG).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-500f, -40f))
            moveBy(Offset(-500f, -40f))
            release()
        }
        waitForIdle()

        val settled = onNodeWithTag(READ_LATER_BUBBLE_TAG).getBoundsInRoot()
        assertEquals(12f, settled.left.value, 1.5f)
        assertTrue(store.read().isAtLeftEdge)
    }

    @Test
    fun thePersistedPlacementIsWhereTheBubbleComesBack() = runSkikoComposeUiTest(size = window) {
        val store = InMemoryReadLaterBubblePlacementStoreV2(
            ReadLaterBubblePlacementV2(xTravel = -400f, yTravel = -60f),
        )
        setContent { BubbleHost(store = store) }
        waitForIdle()

        val bounds = onNodeWithTag(READ_LATER_BUBBLE_TAG).getBoundsInRoot()
        // The node's right edge is the right-edge anchor plus the stored offset;
        // spacing.s4 = 12dp and spacing.s5 = 16dp on this theme.
        assertEquals(1268f - 400f, bounds.right.value, 1.5f)
        assertEquals(784f - 60f, bounds.bottom.value, 1.5f)
    }

    @Test
    fun aDragBeyondTheWindowKeepsTheBubbleInsideIt() = runSkikoComposeUiTest(size = window) {
        val store = InMemoryReadLaterBubblePlacementStoreV2()
        setContent { BubbleHost(store = store) }
        waitForIdle()

        onNodeWithTag(READ_LATER_BUBBLE_TAG).performTouchInput {
            down(center)
            moveBy(Offset(-2000f, -2000f))
            moveBy(Offset(400f, 400f))
            up()
        }
        waitForIdle()

        val bounds = onNodeWithTag(READ_LATER_BUBBLE_TAG).getBoundsInRoot()
        assertTrue(bounds.left.value >= 0f, "the bubble left the window on the left")
        assertTrue(bounds.top.value >= 0f, "the bubble left the window on top")
        assertTrue(bounds.right.value <= 1280f, "the bubble left the window on the right")
        assertTrue(bounds.bottom.value <= 800f, "the bubble left the window on the bottom")
    }
}
