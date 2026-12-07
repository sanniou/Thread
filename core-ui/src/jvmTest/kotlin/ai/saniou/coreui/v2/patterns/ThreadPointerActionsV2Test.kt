package ai.saniou.coreui.v2.patterns

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * One shared pointer grammar for every row type (spec §5.5).
 *
 * Right-click opens the row's menu, middle-click opens the row in the reading
 * pane and long-press remains the touch route. A regression in any of the three
 * leaves the row back at "left click only", which is exactly the defect the audit
 * found on Thread posts, Library, Inbox and Channel rows.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPointerActionsV2Test {

    @Test
    fun buttonClassifierPrefersBackThenMiddleThenSecondary() {
        assertEquals(
            ThreadPointerButtonV2.Back,
            threadPointerButtonV2(secondary = true, tertiary = true, back = true),
        )
        assertEquals(
            ThreadPointerButtonV2.Tertiary,
            threadPointerButtonV2(secondary = true, tertiary = true, back = false),
        )
        assertEquals(
            ThreadPointerButtonV2.Secondary,
            threadPointerButtonV2(secondary = true, tertiary = false, back = false),
        )
        assertNull(threadPointerButtonV2(secondary = false, tertiary = false, back = false))
    }

    @Test
    fun rightClickOpensTheContextMenu() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadListRow(
                    title = "Right click me",
                    meta = "meta",
                    onClick = {},
                    modifier = Modifier.testTag("row"),
                    contextMenuItems = listOf(
                        ThreadPopoverEntryV2.Item(label = "打开", onClick = {}),
                        ThreadPopoverEntryV2.Item(label = "收藏", onClick = {}),
                    ),
                )
            }
        }

        onNodeWithTag("row").performMouseInput { rightClick() }
        waitForIdle()

        onNodeWithText("打开").assertExists()
        onNodeWithText("收藏").assertExists()
    }

    @Test
    fun middleClickOpensTheRowWithoutASecondClick() = runComposeUiTest {
        var opens = 0
        setContent {
            ThreadV2TestTheme {
                ThreadListRow(
                    title = "Middle click me",
                    meta = "meta",
                    onClick = { opens += 1 },
                    modifier = Modifier.testTag("row"),
                )
            }
        }

        onNodeWithTag("row").performMouseInput { click(button = MouseButton.Tertiary) }
        waitForIdle()

        assertEquals(1, opens)
    }

    @Test
    fun middleClickCanUseADifferentPaneAction() = runComposeUiTest {
        var opens = 0
        var plainClicks = 0
        setContent {
            ThreadV2TestTheme {
                ThreadListRow(
                    title = "Middle click me",
                    meta = "meta",
                    onClick = { plainClicks += 1 },
                    onMiddleClick = { opens += 1 },
                    modifier = Modifier.testTag("row"),
                )
            }
        }

        onNodeWithTag("row").performMouseInput { click(button = MouseButton.Tertiary) }
        waitForIdle()

        assertEquals(1, opens)
        assertEquals(0, plainClicks)
    }

    @Test
    fun longPressOpensTheSameMenuOnTouchInput() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadListRow(
                    title = "Long press me",
                    meta = "meta",
                    onClick = {},
                    modifier = Modifier.testTag("row"),
                    contextMenuItems = listOf(
                        ThreadPopoverEntryV2.Item(label = "打开", onClick = {}),
                    ),
                )
            }
        }

        onNodeWithTag("row").performMouseInput { longClick() }
        waitForIdle()

        onNodeWithText("打开").assertExists()
    }

    @Test
    fun theSharedLongPressModifierClaimsOnlyTheHold() = runComposeUiTest {
        var holds = 0
        setContent {
            ThreadV2TestTheme {
                Box(
                    Modifier
                        .size(120.dp)
                        .testTag("hold")
                        .threadLongPressV2 { holds += 1 },
                )
            }
        }

        onNodeWithTag("hold").performTouchInput { click() }
        waitForIdle()
        assertEquals(0, holds, "a tap is not a hold")

        onNodeWithTag("hold").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1, holds)
    }

    @Test
    fun aRowThatOwnsItsTapTakesBothGesturesFromOneDetector() = runComposeUiTest {
        // The sub-post row's tap loads the page and its hold opens the menu: one detector owns
        // both, so a hold is never also reported as a tap.
        var holds = 0
        var taps = 0
        setContent {
            ThreadV2TestTheme {
                Box(
                    Modifier
                        .size(120.dp)
                        .testTag("row")
                        .threadLongPressV2(onTap = { taps += 1 }, onLongClick = { holds += 1 }),
                )
            }
        }

        onNodeWithTag("row").performTouchInput { click() }
        waitForIdle()
        assertEquals(1, taps)
        assertEquals(0, holds)

        onNodeWithTag("row").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1, taps, "a hold is not a tap")
        assertEquals(1, holds)
    }

    @Test
    fun aChildThatHandledThePressDoesNotOpenTheRowMenu() = runComposeUiTest {
        var holds = 0
        setContent {
            ThreadV2TestTheme {
                Box(
                    Modifier
                        .size(200.dp)
                        .testTag("hold")
                        .threadLongPressV2 { holds += 1 },
                ) {
                    Box(
                        Modifier
                            .size(100.dp)
                            .testTag("child")
                            .clickable { },
                    )
                }
            }
        }

        onNodeWithTag("child").performTouchInput { longClick() }
        waitForIdle()

        assertEquals(0, holds, "a child button owns its own press")
    }
}
