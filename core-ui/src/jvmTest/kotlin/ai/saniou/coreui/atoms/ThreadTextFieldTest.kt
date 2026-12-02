package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadTextFieldTest {

    @Test
    fun labelAndSupportingTextRender() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadTextField(
                    value = "",
                    onValueChange = {},
                    label = "Email",
                    supportingText = "We never share it",
                )
            }
        }

        onNodeWithText("Email").assertIsDisplayed()
        onNodeWithText("We never share it").assertIsDisplayed()
    }

    @Test
    fun placeholderShowsWhileAnUnlabelledFieldIsEmpty() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadTextField(
                    value = "",
                    onValueChange = {},
                    placeholder = "you@example.com",
                )
            }
        }

        onNodeWithText("you@example.com").assertIsDisplayed()
    }

    @Test
    fun typedValueReachesOnValueChange() = runComposeUiTest {
        var latest = ""
        setContent {
            ThreadTestTheme {
                var value by remember { mutableStateOf("") }
                ThreadTextField(
                    value = value,
                    onValueChange = {
                        latest = it
                        value = it
                    },
                    label = "Query",
                )
            }
        }

        onAllNodes(hasSetTextAction()).assertCountEquals(1)
        onAllNodes(hasSetTextAction())[0].performTextInput("compose")

        assertEquals("compose", latest)
        onNodeWithText("compose").assertIsDisplayed()
    }

    @Test
    fun everyAppearanceRendersOneEditableField() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadTextFieldAppearance.entries.forEach { appearance ->
                        ThreadTextField(
                            value = "",
                            onValueChange = {},
                            appearance = appearance,
                            label = "label-${appearance.name}",
                        )
                    }
                }
            }
        }

        ThreadTextFieldAppearance.entries.forEach { appearance ->
            onNodeWithText("label-${appearance.name}").assertIsDisplayed()
        }
        onAllNodes(hasSetTextAction()).assertCountEquals(ThreadTextFieldAppearance.entries.size)
    }

    @Test
    fun disabledFieldIsNotEnabled() = runComposeUiTest {
        var changes = 0
        setContent {
            ThreadTestTheme {
                ThreadTextField(
                    value = "",
                    onValueChange = { changes++ },
                    label = "Locked",
                    enabled = false,
                )
            }
        }

        // Disabled BasicTextField drops the SetText action; the merged field node keeps the label.
        onNodeWithText("Locked").assertIsNotEnabled()
        assertEquals(0, changes)
    }

    @Test
    fun errorStateKeepsSupportingCopyVisible() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadTextField(
                    value = "not-an-email",
                    onValueChange = {},
                    label = "Email",
                    isError = true,
                    supportingText = "Enter a valid address",
                )
            }
        }

        onAllNodes(hasSetTextAction())[0].assertIsEnabled()
        onNodeWithText("Enter a valid address").assertIsDisplayed()
        onNodeWithText("not-an-email").assertIsDisplayed()
    }
}
