package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadButtonTest {

    @Test
    fun everyVariantInvokesOnClick() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadButtonVariant.entries.forEach { variant ->
                        ThreadButton(
                            onClick = { clicks++ },
                            text = "button-${variant.name}",
                            variant = variant,
                        )
                    }
                }
            }
        }

        ThreadButtonVariant.entries.forEach { variant ->
            onNodeWithText("button-${variant.name}")
                .assertIsEnabled()
                .performClick()
        }

        assertEquals(ThreadButtonVariant.entries.size, clicks)
    }

    @Test
    fun disabledButtonDoesNotInvokeOnClick() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadButton(onClick = { clicks++ }, text = "Save", enabled = false)
            }
        }

        val button = onNodeWithText("Save")
        button.assertIsNotEnabled()
        button.performClick()

        assertEquals(0, clicks)
    }

    @Test
    fun loadingDisablesClickAndExposesProgressSemantics() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadButton(onClick = { clicks++ }, text = "Save", loading = true)
            }
        }

        val button = onNodeWithText("Save")
        button.assertIsNotEnabled()
        onNode(
            matcher = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate),
            useUnmergedTree = true,
        ).assertExists()

        button.performClick()

        assertEquals(0, clicks)
    }
}
