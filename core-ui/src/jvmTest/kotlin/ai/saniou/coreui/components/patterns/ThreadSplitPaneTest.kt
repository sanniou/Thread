package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.ThreadTestTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadSplitPaneTest {

    @Test
    fun semanticsResizeRespectsListAndReadingMinimums() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Box(Modifier.requiredSize(900.dp, 400.dp)) {
                    ThreadSplitPane(
                        first = {
                            Box(Modifier.fillMaxSize())
                        },
                        second = {
                            Box(Modifier.fillMaxSize())
                        },
                        minFirst = 320.dp,
                        minSecond = 440.dp,
                        firstPaneTestTag = "left",
                        secondPaneTestTag = "right",
                        splitterTestTag = "splitter",
                    )
                }
            }
        }

        onNodeWithTag("splitter").performSemanticsAction(SemanticsActions.SetProgress) { set ->
            set(0f)
        }
        val collapsedLeft = onNodeWithTag("left").widthDp()
        val expandedRight = onNodeWithTag("right").widthDp()
        assertTrue(collapsedLeft >= 319.dp, "left pane collapsed to $collapsedLeft")
        assertTrue(expandedRight >= 439.dp, "right pane collapsed to $expandedRight")

        onNodeWithTag("splitter").performSemanticsAction(SemanticsActions.SetProgress) { set ->
            set(1f)
        }
        val expandedLeft = onNodeWithTag("left").widthDp()
        val collapsedRight = onNodeWithTag("right").widthDp()
        assertTrue(expandedLeft <= 452.dp, "left pane over-expanded to $expandedLeft")
        assertTrue(collapsedRight >= 439.dp, "right pane below minimum at $collapsedRight")
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.widthDp() =
        getUnclippedBoundsInRoot().let { it.right - it.left }

    @Test
    fun splitterIsFocusableForKeyboardResize() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Box(Modifier.requiredSize(900.dp, 300.dp)) {
                    ThreadSplitPane(
                        first = { Box(Modifier.fillMaxSize()) },
                        second = { Box(Modifier.fillMaxSize()) },
                        splitterTestTag = "splitter",
                    )
                }
            }
        }

        onNodeWithTag("splitter")
            .requestFocus()
            .assertIsFocused()
    }
}
