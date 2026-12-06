package ai.saniou.coreui.v2.patterns

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Escape is the only keyboard way out of an overlay.
 *
 * The sheet used to render a scrim and nothing else, so Escape reached the shell and
 * popped the route *behind* the dialog: the reader lost their reading position while the
 * dialog stayed on screen. The handler is a preview pass on the sheet subtree so it also
 * wins while one of the sheet's own text fields holds focus.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadSheetScaffoldV2Test {

    @Test
    fun escapeDismissesTheSheet() = runComposeUiTest {
        var dismissals = 0
        setContent {
            ThreadV2TestTheme {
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
            ThreadV2TestTheme {
                ThreadSheetScaffold(
                    title = "跳转楼层",
                    onDismiss = { dismissals += 1 },
                    modifier = Modifier.testTag("sheet"),
                ) {
                    ThreadTextFieldV2ForTest()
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
    private fun ThreadTextFieldV2ForTest() {
        ai.saniou.coreui.v2.primitives.ThreadTextField(
            value = "",
            onValueChange = {},
            label = "楼层",
            modifier = Modifier.testTag("field"),
        )
    }
}
