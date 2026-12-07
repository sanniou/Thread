package ai.saniou.thread.v2.auth

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.V2TestTheme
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
class AuthOnboardingSheetV2Test {

    private val sources = listOf(
        AuthOnboardingSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canLogin = true),
        AuthOnboardingSourceV2("nmb", "A岛", ThreadSourceV2.Nmbxd, canLogin = true),
    )

    private val events = mutableListOf<AuthOnboardingEventV2>()

    @Composable
    private fun Host(state: AuthOnboardingStateV2) {
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            AuthOnboardingSheetV2(state = state, onEvent = { events += it })
        }
    }

    @Test
    fun theWelcomePanelOffersGuestAndLoginOnly() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(AuthOnboardingStateV2(visible = true, sources = sources)) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTagV2).assertExists()
        onNodeWithText("Thread").assertExists()
        onNodeWithText("无需账户也能阅读、搜索和关注板块。").assertExists()
        onNodeWithTag("onboarding-login").assertExists()
        onNodeWithTag("onboarding-guest").performClick()

        assertEquals(AuthOnboardingEventV2.ContinueAsGuest, events.single())
    }

    @Test
    fun loginLeadsToTheRealSourceList() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(AuthOnboardingStateV2(visible = true, sources = sources)) }
        waitForIdle()

        onNodeWithTag("onboarding-login").performClick()
        assertEquals(AuthOnboardingEventV2.ContinueToSources, events.single())
    }

    @Test
    fun theSourceStepShowsOnlyLoginCapableSources() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    AuthOnboardingStateV2(
                        visible = true,
                        step = AuthOnboardingStepV2.Sources,
                        sources = sources + AuthOnboardingSourceV2(
                            "feed",
                            "订阅",
                            ThreadSourceV2.Feed,
                            canLogin = false,
                        ),
                    ),
                )
            }
            waitForIdle()

            onNodeWithTag("onboarding-source-tieba").assertExists()
            onNodeWithTag("onboarding-source-nmb").performClick()
            onNodeWithTag("onboarding-source-feed").assertDoesNotExist()
            assertEquals(AuthOnboardingEventV2.LoginWith("nmb"), events.single())
        }

    @Test
    fun anEmptyCatalogSaysSoInsteadOfShowingNothing() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    AuthOnboardingStateV2(
                        visible = true,
                        step = AuthOnboardingStepV2.Sources,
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
                AuthOnboardingStateV2(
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
        setContent { Host(AuthOnboardingStateV2(visible = false, sources = sources)) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTagV2).assertDoesNotExist()
    }
}
