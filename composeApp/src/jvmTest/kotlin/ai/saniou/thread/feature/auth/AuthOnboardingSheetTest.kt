package ai.saniou.thread.feature.auth

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The first-run surface must expose exactly the two real outcomes and dispatch them, and it must
 * not render at all once the choice is stored.
 */
@OptIn(ExperimentalTestApi::class)
class AuthOnboardingSheetTest {

    private val sources = listOf(
        AuthOnboardingSource("tieba", "贴吧", ThreadSource.Tieba, canLogin = true),
        AuthOnboardingSource("nmb", "A岛", ThreadSource.Nmbxd, canLogin = true),
    )

    private val events = mutableListOf<AuthOnboardingEvent>()

    @Composable
    private fun Host(state: AuthOnboardingState) {
        TestTheme(width = 1280.dp, height = 800.dp) {
            AuthOnboardingSheet(state = state, onEvent = { events += it })
        }
    }

    @Test
    fun theWelcomePanelOffersGuestAndLoginOnly() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(AuthOnboardingState(visible = true, sources = sources)) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTag).assertExists()
        onNodeWithText("Thread").assertExists()
        onNodeWithText("无需账户也能阅读、搜索和关注板块。").assertExists()
        onNodeWithTag("onboarding-login").assertExists()
        onNodeWithTag("onboarding-guest").performClick()

        assertEquals(AuthOnboardingEvent.ContinueAsGuest, events.single())
    }

    @Test
    fun loginLeadsToTheRealSourceList() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(AuthOnboardingState(visible = true, sources = sources)) }
        waitForIdle()

        onNodeWithTag("onboarding-login").performClick()
        assertEquals(AuthOnboardingEvent.ContinueToSources, events.single())
    }

    @Test
    fun theSourceStepShowsOnlyLoginCapableSources() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    AuthOnboardingState(
                        visible = true,
                        step = AuthOnboardingStep.Sources,
                        sources = sources + AuthOnboardingSource(
                            "feed",
                            "订阅",
                            ThreadSource.Feed,
                            canLogin = false,
                        ),
                    ),
                )
            }
            waitForIdle()

            onNodeWithTag("onboarding-source-tieba").assertExists()
            onNodeWithTag("onboarding-source-nmb").performClick()
            onNodeWithTag("onboarding-source-feed").assertDoesNotExist()
            assertEquals(AuthOnboardingEvent.LoginWith("nmb"), events.single())
        }

    @Test
    fun anEmptyCatalogSaysSoInsteadOfShowingNothing() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    AuthOnboardingState(
                        visible = true,
                        step = AuthOnboardingStep.Sources,
                    ),
                )
            }
            waitForIdle()

            onNodeWithTag("onboarding-no-sources").assertExists()
            onNodeWithTag("onboarding-guest").assertExists()
        }

    @Test
    fun aFailedChoiceKeepsTheReasonVisible() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent {
            Host(
                AuthOnboardingState(
                    visible = true,
                    sources = sources,
                    error = "设置存储不可用",
                ),
            )
        }
        waitForIdle()

        onNodeWithTag("onboarding-error").assertExists()
        onNodeWithText("设置存储不可用").assertExists()
    }

    @Test
    fun anAlreadyDecidedInstallComposesNothing() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(AuthOnboardingState(visible = false, sources = sources)) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTag).assertDoesNotExist()
    }
}
