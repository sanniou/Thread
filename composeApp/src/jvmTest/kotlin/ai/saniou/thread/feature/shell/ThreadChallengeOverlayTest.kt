package ai.saniou.thread.feature.shell

import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.feature.TestTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Cloudflare verification is the only surface that can answer a suspended request.
 *
 * A challenge that renders nothing leaves the network plugin's `await()` uncompleted, so
 * every later read on that source queues behind it — the regression that made the
 * shell deadlock after the default-UI switch.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadChallengeOverlayTest {

    @Test
    fun noChallengeRendersNothing() = runComposeUiTest {
        setContent {
            TestTheme(width = 392.dp, height = 844.dp) {
                ThreadChallengeOverlay(challenge = null, onDismiss = {}, onSuccess = {})
            }
        }
        waitForIdle()

        onNodeWithText("需要在 discourse 完成人机验证").assertDoesNotExist()
    }

    @Test
    fun challengeNamesItsSourceAndShowsTheVerificationPage() = runComposeUiTest {
        var verifiedUrl: String? = null
        setContent {
            TestTheme(width = 392.dp, height = 844.dp) {
                ThreadChallengeOverlay(
                    challenge = request(sourceId = "discourse", url = "https://linux.do/challenge"),
                    onDismiss = {},
                    onSuccess = {},
                    verification = { url, _ -> verifiedUrl = url },
                )
            }
        }
        waitForIdle()

        onNodeWithText("需要在 discourse 完成人机验证").assertIsDisplayed()
        assertEquals("https://linux.do/challenge", verifiedUrl)
    }

    @Test
    fun dismissingReportsFailureSoTheSuspendedRequestIsReleased() = runComposeUiTest {
        var dismissals = 0
        setContent {
            TestTheme(width = 392.dp, height = 844.dp) {
                ThreadChallengeOverlay(
                    challenge = request(sourceId = "nmb"),
                    onDismiss = { dismissals += 1 },
                    onSuccess = {},
                    verification = { _, _ -> Text("verification") },
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("关闭验证").performClick()

        assertEquals(1, dismissals)
    }

    @Test
    fun aVerifiedChallengeHandsTheCookiesToTheHandler() = runComposeUiTest {
        var cookies: String? = null
        var verify: ((String) -> Unit)? = null
        setContent {
            TestTheme(width = 392.dp, height = 844.dp) {
                ThreadChallengeOverlay(
                    challenge = request(sourceId = "discourse"),
                    onDismiss = {},
                    onSuccess = { cookies = it },
                    verification = { _, onVerified -> verify = onVerified },
                )
            }
        }
        waitForIdle()

        verify?.invoke("cf_clearance=abc; other=1")

        assertEquals("cf_clearance=abc; other=1", cookies)
    }

    private fun request(
        sourceId: String,
        url: String = "https://example.com/challenge",
    ) = UiChallengeHandler.ChallengeRequest(sourceId = sourceId, url = url, onResult = {})
}
