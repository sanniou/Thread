package ai.saniou.coreui.patterns

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.material3.Text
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
import thread.core_ui.generated.resources.state_empty_no_data

@OptIn(ExperimentalTestApi::class)
class ThreadStateHostTest {

    @Test
    fun loadingSlotRenders() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadStateHost<String>(
                    state = ThreadUiState.Loading,
                    loading = { Text("loading-slot") },
                    content = { value, _ -> Text("content-$value") },
                )
            }
        }

        onNodeWithText("loading-slot").assertIsDisplayed()
        onNodeWithText("content-payload").assertDoesNotExist()
    }

    @Test
    fun contentSlotReceivesValue() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadStateHost(
                    state = ThreadUiState.Content("payload"),
                    content = { value, refreshing -> Text("$value/$refreshing") },
                )
            }
        }

        onNodeWithText("payload/false").assertIsDisplayed()
    }

    @Test
    fun refreshingContentStaysMounted() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadStateHost(
                    state = ThreadUiState.Content("payload", refreshing = true),
                    content = { value, refreshing -> Text("$value/$refreshing") },
                )
            }
        }

        onNodeWithText("payload/true").assertIsDisplayed()
    }

    @Test
    fun customEmptySlotOverridesDefault() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadStateHost<String>(
                    state = ThreadUiState.Empty(),
                    empty = { Text("custom-empty") },
                    content = { _, _ -> Text("content") },
                )
            }
        }

        onNodeWithText("custom-empty").assertIsDisplayed()
    }

    @Test
    fun defaultEmptyStateRendersReasonCopyAndAction() = runComposeUiTest {
        var actions = 0
        var emptyTitle = ""
        setContent {
            ThreadTestTheme {
                emptyTitle = stringResource(Res.string.state_empty_no_data)
                ThreadStateHost<String>(
                    state = ThreadUiState.Empty(
                        reason = ThreadEmptyReason.NoData,
                        actionLabel = "Reload",
                        onAction = { actions++ },
                    ),
                    content = { _, _ -> Text("content") },
                )
            }
        }
        waitForIdle()

        onNodeWithText(emptyTitle).assertIsDisplayed()
        onNodeWithText("Reload").performClick()

        assertEquals(1, actions)
    }

    @Test
    fun defaultErrorStateRendersMessageAndRetryCallback() = runComposeUiTest {
        var retries = 0
        var retryLabel = ""
        setContent {
            ThreadTestTheme {
                retryLabel = stringResource(Res.string.action_retry)
                ThreadStateHost<String>(
                    state = ThreadUiState.Error(
                        error = ThreadUiError(message = "boom"),
                        onRetry = { retries++ },
                    ),
                    content = { _, _ -> Text("content") },
                )
            }
        }
        waitForIdle()

        onNodeWithText("boom").assertIsDisplayed()
        onNodeWithText(retryLabel).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun nonRetryableErrorHidesRetryAction() = runComposeUiTest {
        var retryLabel = ""
        setContent {
            ThreadTestTheme {
                retryLabel = stringResource(Res.string.action_retry)
                ThreadErrorState(
                    state = ThreadUiState.Error(
                        error = ThreadUiError(message = "boom", retryable = false),
                        onRetry = {},
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithText("boom").assertIsDisplayed()
        onNodeWithText(retryLabel).assertDoesNotExist()
    }
}
