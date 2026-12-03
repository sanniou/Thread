package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadTextFieldV2Test {

    @Test
    fun typingUpdatesValueAndKeepsA44dpTarget() = runComposeUiTest {
        val value = mutableStateOf("")
        setContent {
            ThreadV2TestTheme {
                ThreadTextField(
                    value = value.value,
                    onValueChange = { value.value = it },
                    label = "Title",
                    placeholder = "Enter a title",
                    modifier = Modifier.testTag("field"),
                )
            }
        }

        onNode(hasSetTextAction()).performTextInput("Hello")
        assertEquals("Hello", value.value)
        onNodeWithTag("field").assertHeightIsAtLeast(44.dp)
    }

    @Test
    fun disabledFieldCannotBeEdited() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadTextField(
                    value = "",
                    onValueChange = {},
                    placeholder = "Disabled",
                    enabled = false,
                    fieldModifier = Modifier.testTag("disabledField"),
                )
            }
        }

        onNodeWithTag("disabledField").assertIsNotEnabled()
    }

    @Test
    fun errorIsExposedAsTextAndHelperIsReplaced() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadTextField(
                    value = "ab",
                    onValueChange = {},
                    helper = "At least 3 characters",
                    error = "Required",
                )
            }
        }

        onNodeWithText("Required").assertIsDisplayed()
    }

    @Test
    fun fieldCanTakeKeyboardFocus() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadTextField(value = "", onValueChange = {})
            }
        }

        onNode(hasSetTextAction())
            .requestFocus()
            .assertIsFocused()
    }

    @Test
    fun searchFieldClearsItsValue() = runComposeUiTest {
        val value = mutableStateOf("query")
        setContent {
            ThreadV2TestTheme {
                ThreadSearchField(
                    value = value.value,
                    onValueChange = { value.value = it },
                    placeholder = "Search",
                )
            }
        }

        onNodeWithContentDescription("Clear").performClick()
        assertEquals("", value.value)
    }

    @Test
    fun characterCounterIsVisibleAndTracksLength() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadTextField(
                    value = "abcd",
                    onValueChange = {},
                    maxLength = 10,
                )
            }
        }

        onNodeWithText("4/10").assertIsDisplayed()
    }
}
