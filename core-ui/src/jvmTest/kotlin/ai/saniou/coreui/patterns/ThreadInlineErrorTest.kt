package ai.saniou.coreui.patterns

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.action_retry

@OptIn(ExperimentalTestApi::class)
class ThreadInlineErrorTest {

    @Test
    fun messageAndRetryActionRender() = runComposeUiTest {
        var retries = 0
        var retryLabel = ""
        setContent {
            ThreadTestTheme {
                retryLabel = stringResource(Res.string.action_retry)
                ThreadInlineError(message = "Section failed to load", onRetry = { retries++ })
            }
        }
        waitForIdle()

        onNodeWithText("Section failed to load").assertIsDisplayed()
        onNodeWithText(retryLabel).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun customRetryLabelOverridesTheDefault() = runComposeUiTest {
        var retries = 0
        setContent {
            ThreadTestTheme {
                ThreadInlineError(
                    message = "boom",
                    onRetry = { retries++ },
                    retryLabel = "Try again",
                )
            }
        }

        onNodeWithText("Try again").performClick()

        assertEquals(1, retries)
    }
}
