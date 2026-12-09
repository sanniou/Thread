package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.ThreadTestTheme
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Escape is the only keyboard way out of an overlay.
 *
 * The sheet used to render a scrim and nothing else, so Escape reached the shell and
 * popped the route *behind* the dialog: the reader lost their reading position while the
 * dialog stayed on screen. The handler is a preview pass on the sheet subtree so it also
 * wins while one of the sheet's own text fields holds focus.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadSheetScaffoldTest {

    @Test
    fun escapeDismissesTheSheet() = runComposeUiTest {
        var dismissals = 0
        setContent {
            ThreadTestTheme {
                ThreadSheetScaffold(
                    title = "跳转楼层",
                    onDismiss = { dismissals += 1 },
                    modifier = Modifier.testTag("sheet"),
                ) {
                    Text("内容")
                }
            }
        }
        waitForIdle()

        onNodeWithTag("sheet").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()

        assertEquals(1, dismissals)
    }

    @Test
    fun escapeIsTakenEvenWhileASheetFieldHasFocus() = runComposeUiTest {
        var dismissals = 0
        setContent {
            ThreadTestTheme {
                ThreadSheetScaffold(
                    title = "跳转楼层",
                    onDismiss = { dismissals += 1 },
                    modifier = Modifier.testTag("sheet"),
                ) {
                    ThreadTextFieldForTest()
                }
            }
        }
        waitForIdle()

        // Focus the field, then Escape: the sheet closes instead of swallowing the key.
        onNodeWithTag("field").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()

        assertEquals(1, dismissals)
    }

    @androidx.compose.runtime.Composable
    private fun ThreadTextFieldForTest() {
        ai.saniou.coreui.components.primitives.ThreadTextField(
            value = "",
            onValueChange = {},
            label = "楼层",
            modifier = Modifier.testTag("field"),
        )
    }
}

/**
 * The handle used to be a 32x4 drawer decoration: it looked draggable and did nothing.
 *
 * These tests inject real vertical drags on the handle with a phone window geometry
 * (the handle only exists where the sheet is a bottom sheet) and assert the three
 * documented outcomes: a released drag past the threshold closes the sheet exactly
 * once, a drag that stays below it springs back to the exact starting position, and a
 * drag that starts inside scrollable content scrolls that content instead.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadSheetScaffoldDragTest {

    private val phone = androidx.compose.ui.geometry.Size(392f, 844f)

    @androidx.compose.runtime.Composable
    private fun PhoneSheet(
        onDismiss: () -> Unit,
        dismissible: Boolean = true,
        content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
            Text("内容")
        },
    ) {
        ThreadTestTheme(window = ThreadWindowGeometry.Phone) {
            ThreadSheetScaffold(
                title = "跳转楼层",
                onDismiss = onDismiss,
                dismissible = dismissible,
                content = content,
            )
        }
    }

    @Test
    fun draggingTheHandlePastTheThresholdDismissesTheSheetExactlyOnce() =
        runSkikoComposeUiTest(size = phone) {
            var dismissals = 0
            setContent { PhoneSheet(onDismiss = { dismissals += 1 }) }
            waitForIdle()

            onNodeWithTag(ThreadSheetHandleTestTag).performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(0f, 30f))
                moveBy(androidx.compose.ui.geometry.Offset(0f, 120f))
                moveBy(androidx.compose.ui.geometry.Offset(0f, 120f))
                up()
            }
            waitForIdle()

            assertEquals(1, dismissals)
        }

    @Test
    fun aShortDragFollowsThePointerAndSpringsBackToWhereItStarted() =
        runSkikoComposeUiTest(size = phone) {
            var dismissals = 0
            setContent { PhoneSheet(onDismiss = { dismissals += 1 }) }
            waitForIdle()
            val restingTop = onNodeWithTag(ThreadSheetSurfaceTestTag)
                .getBoundsInRoot().top.value

            // Freeze the clock: the injected drag has to produce one layout pass so
            // the sheet's position can be read while it is displaced, and the spring
            // back must not run before that read.
            mainClock.autoAdvance = false
            onNodeWithTag(ThreadSheetHandleTestTag).performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(0f, 30f))
                moveBy(androidx.compose.ui.geometry.Offset(0f, 30f))
            }
            mainClock.advanceTimeByFrame()
            val followed = onNodeWithTag(ThreadSheetSurfaceTestTag)
                .getBoundsInRoot().top.value
            // Release the pointer: the drag ends below the threshold and must spring back.
            onNodeWithTag(ThreadSheetHandleTestTag).performTouchInput { up() }
            mainClock.autoAdvance = true
            waitForIdle()

            // The sheet really followed the pointer (60dp down) ...
            assertEquals(restingTop + 60f, followed, 3f)
            // ... and came back to exactly where it was, without dismissing.
            val settledTop = onNodeWithTag(ThreadSheetSurfaceTestTag)
                .getBoundsInRoot().top.value
            assertEquals(restingTop, settledTop, 1f)
            assertEquals(0, dismissals)
        }

    @Test
    fun anUpwardDragNeitherMovesTheSheetNorDismissesIt() =
        runSkikoComposeUiTest(size = phone) {
            var dismissals = 0
            setContent { PhoneSheet(onDismiss = { dismissals += 1 }) }
            waitForIdle()
            val restingTop = onNodeWithTag(ThreadSheetSurfaceTestTag)
                .getBoundsInRoot().top.value
            var duringDrag = 0f

            onNodeWithTag(ThreadSheetHandleTestTag).performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(0f, -40f))
                moveBy(androidx.compose.ui.geometry.Offset(0f, -120f))
                duringDrag = onNodeWithTag(ThreadSheetSurfaceTestTag)
                    .getBoundsInRoot().top.value
                up()
            }
            waitForIdle()

            assertEquals(restingTop, duringDrag, 0.5f)
            assertEquals(0, dismissals)
        }

    @Test
    fun aDragThatStartsOnScrollableContentScrollsInsteadOfDismissing() =
        runSkikoComposeUiTest(size = phone) {
            var dismissals = 0
            setContent {
                PhoneSheet(onDismiss = { dismissals += 1 }) {
                    androidx.compose.foundation.layout.Column(
                        modifier = androidx.compose.ui.Modifier
                            .heightIn(min = 600.dp),
                    ) {
                        Text(
                            "第一行",
                            modifier = Modifier.testTag("row-0"),
                        )
                        repeat(20) { index ->
                            Text("行 $index", modifier = Modifier.padding(vertical = 20.dp))
                        }
                    }
                }
            }
            waitForIdle()
            val sheetTop = onNodeWithTag(ThreadSheetSurfaceTestTag).getBoundsInRoot().top.value
            val rowTop = onNodeWithTag("row-0").getBoundsInRoot().top.value

            onNodeWithTag("row-0").performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(0f, -60f))
                moveBy(androidx.compose.ui.geometry.Offset(0f, -160f))
                up()
            }
            waitForIdle()

            // Content scrolled up ...
            assertTrue(
                onNodeWithTag("row-0").getBoundsInRoot().top.value < rowTop - 50f,
                "the content did not scroll",
            )
            // ... and the sheet itself stayed put and stayed open.
            assertEquals(sheetTop, onNodeWithTag(ThreadSheetSurfaceTestTag).getBoundsInRoot().top.value, 1f)
            assertEquals(0, dismissals)
        }

    @Test
    fun aNonDismissibleSheetIgnoresTheDrag() = runSkikoComposeUiTest(size = phone) {
        var dismissals = 0
        setContent { PhoneSheet(onDismiss = { dismissals += 1 }, dismissible = false) }
        waitForIdle()
        val restingTop = onNodeWithTag(ThreadSheetSurfaceTestTag).getBoundsInRoot().top.value
        var duringDrag = 0f

        onNodeWithTag(ThreadSheetHandleTestTag).performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 120f))
            moveBy(androidx.compose.ui.geometry.Offset(0f, 240f))
            duringDrag = onNodeWithTag(ThreadSheetSurfaceTestTag).getBoundsInRoot().top.value
            up()
        }
        waitForIdle()

        assertEquals(restingTop, duringDrag, 0.5f)
        assertEquals(0, dismissals)
    }
}
