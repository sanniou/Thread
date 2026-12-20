package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Cloudflare verification is the only surface that can answer a suspended request.
 *
 * The network layer's plugin suspends a Cloudflare 403 until a `ChallengeHandler`
 * answers. Without a mounted overlay that suspension ends only on the plugin's
 * timeout and every later read on that source queues behind its mutex — the
 * regression that made the shell deadlock after the legacy UI was removed.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadChallengeOverlayTest {

    private fun request(
        sourceId: String = "discourse",
        url: String = "https://linux.do/challenge",
    ) = UiChallengeHandler.ChallengeRequest(sourceId = sourceId, url = url, onResult = {})

    @Test
    fun noChallengeRendersNothing() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadChallengeOverlay(challenge = null, onDismiss = {}, onSuccess = {})
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadChallengeOverlayTag).assertDoesNotExist()
        onNodeWithText("需要在 discourse 完成人机验证").assertDoesNotExist()
    }

    @Test
    fun challengeNamesItsSourceAndShowsTheVerificationPage() = runDesktopComposeUiTest {
        var verifiedUrl: String? = null
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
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
    fun dismissingReportsFailureSoTheSuspendedRequestIsReleased() = runDesktopComposeUiTest {
        var dismissals = 0
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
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
        waitForIdle()

        assertEquals(1, dismissals)
    }

    @Test
    fun aVerifiedChallengeHandsTheCookiesToTheHandler() = runDesktopComposeUiTest {
        var cookies: String? = null
        var verify: ((String) -> Unit)? = null
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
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
}
