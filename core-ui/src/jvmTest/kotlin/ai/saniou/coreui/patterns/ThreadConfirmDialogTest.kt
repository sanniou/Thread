package ai.saniou.coreui.patterns

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.action_cancel

@OptIn(ExperimentalTestApi::class)
class ThreadConfirmDialogTest {

    @Test
    fun titleMessageAndBothActionsRender() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadConfirmDialog(
                    title = "Delete bookmark",
                    message = "This cannot be undone",
                    confirmLabel = "Delete",
                    dismissLabel = "Keep",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        onNodeWithText("Delete bookmark").assertIsDisplayed()
        onNodeWithText("This cannot be undone").assertIsDisplayed()
        onNodeWithText("Delete").assertIsEnabled()
        onNodeWithText("Keep").assertIsDisplayed()
    }

    @Test
    fun confirmAndDismissFireTheirCallbacks() = runComposeUiTest {
        var confirms = 0
        var dismisses = 0
        setContent {
            ThreadTestTheme {
                ThreadConfirmDialog(
                    title = "Delete bookmark",
                    message = "Irreversible",
                    confirmLabel = "Delete",
                    dismissLabel = "Cancel",
                    danger = true,
                    onConfirm = { confirms++ },
                    onDismiss = { dismisses++ },
                )
            }
        }

        onNodeWithText("Delete").performClick()
        assertEquals(1, confirms)

        onNodeWithText("Cancel").performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun confirmDisabledDoesNotFire() = runComposeUiTest {
        var confirms = 0
        setContent {
            ThreadTestTheme {
                ThreadConfirmDialog(
                    title = "Delete bookmark",
                    message = "Irreversible",
                    confirmLabel = "Delete",
                    dismissLabel = "Cancel",
                    confirmEnabled = false,
                    onConfirm = { confirms++ },
                    onDismiss = {},
                )
            }
        }

        onNodeWithText("Delete")
            .assertIsNotEnabled()
            .performClick()

        assertEquals(0, confirms)
    }

    @Test
    fun defaultDismissLabelComesFromResources() = runComposeUiTest {
        var dismisses = 0
        var cancelLabel = ""
        setContent {
            ThreadTestTheme {
                cancelLabel = stringResource(Res.string.action_cancel)
                ThreadConfirmDialog(
                    title = "Delete bookmark",
                    message = "Irreversible",
                    confirmLabel = "Delete",
                    onConfirm = {},
                    onDismiss = { dismisses++ },
                )
            }
        }
        waitForIdle()

        onNodeWithText(cancelLabel).performClick()

        assertEquals(1, dismisses)
    }
}
