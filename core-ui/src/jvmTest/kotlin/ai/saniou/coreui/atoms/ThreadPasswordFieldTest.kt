package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.state_hide_password
import thread.core_ui.generated.resources.state_show_password

@OptIn(ExperimentalTestApi::class)
class ThreadPasswordFieldTest {

    @Test
    fun labelPlaceholderAndSupportingTextRender() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadPasswordField(
                    state = rememberTextFieldState(),
                    label = "Password",
                    placeholder = "••••••••",
                    supportingText = "At least 8 characters",
                )
            }
        }

        onNodeWithText("Password").assertIsDisplayed()
        onNodeWithText("••••••••").assertIsDisplayed()
        onNodeWithText("At least 8 characters").assertIsDisplayed()
    }

    @Test
    fun typingUpdatesTheTextFieldState() = runComposeUiTest {
        lateinit var state: androidx.compose.foundation.text.input.TextFieldState
        setContent {
            ThreadTestTheme {
                state = rememberTextFieldState()
                ThreadPasswordField(state = state, label = "Password")
            }
        }

        onAllNodes(hasSetTextAction()).assertCountEquals(1)
        onAllNodes(hasSetTextAction())[0].performTextInput("s3cret")

        runOnIdle { assertEquals("s3cret", state.text.toString()) }
    }

    @Test
    fun visibilityToggleFlipsContentDescription() = runComposeUiTest {
        var showLabel = ""
        var hideLabel = ""
        setContent {
            ThreadTestTheme {
                showLabel = stringResource(Res.string.state_show_password)
                hideLabel = stringResource(Res.string.state_hide_password)
                ThreadPasswordField(state = rememberTextFieldState())
            }
        }
        waitForIdle()

        onNodeWithContentDescription(showLabel)
            .assertIsEnabled()
            .performClick()

        onNodeWithContentDescription(hideLabel).assertIsDisplayed()
        onNodeWithContentDescription(showLabel).assertDoesNotExist()

        onNodeWithContentDescription(hideLabel).performClick()

        onNodeWithContentDescription(showLabel).assertIsDisplayed()
    }

    @Test
    fun initiallyVisibleStartsWithHideAffordance() = runComposeUiTest {
        var showLabel = ""
        var hideLabel = ""
        setContent {
            ThreadTestTheme {
                showLabel = stringResource(Res.string.state_show_password)
                hideLabel = stringResource(Res.string.state_hide_password)
                ThreadPasswordField(
                    state = rememberTextFieldState(),
                    initiallyVisible = true,
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription(hideLabel).assertIsDisplayed()
        onNodeWithContentDescription(showLabel).assertDoesNotExist()
    }

    @Test
    fun disabledFieldDisablesInputAndToggle() = runComposeUiTest {
        var showLabel = ""
        setContent {
            ThreadTestTheme {
                showLabel = stringResource(Res.string.state_show_password)
                ThreadPasswordField(
                    state = rememberTextFieldState(),
                    enabled = false,
                )
            }
        }
        waitForIdle()

        // BasicSecureTextField drops its SetText action while disabled, so the
        // visibility toggle is the observable disabled entry point.
        onNodeWithContentDescription(showLabel)
            .assertIsNotEnabled()
            .performClick()
        onNodeWithContentDescription(showLabel).assertIsDisplayed()
    }
}
