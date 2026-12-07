package ai.saniou.thread.v2.auth

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.account.AccountShellFeedDependencies
import ai.saniou.thread.v2.account.AccountShellInboxDependencies
import ai.saniou.thread.v2.account.AccountShellLibraryDependencies
import ai.saniou.thread.v2.account.AccountShellThreadDependencies
import ai.saniou.thread.v2.account.AccountStateV2
import ai.saniou.thread.v2.account.FakeAccountDependenciesV2
import ai.saniou.thread.v2.account.accountShellSources
import ai.saniou.thread.v2.account.testAccount
import ai.saniou.thread.v2.account.testAccountSources
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.testHomeState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeAuthOnboarding(
    var completed: Boolean = false,
    private val sourceList: List<AuthOnboardingSourceV2> = listOf(
        AuthOnboardingSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canLogin = true),
        AuthOnboardingSourceV2("nmb", "A岛", ThreadSourceV2.Nmbxd, canLogin = true),
    ),
) : AuthOnboardingDependenciesV2 {
    var persisted: Boolean = false
        private set

    override fun sources(): List<AuthOnboardingSourceV2> = sourceList

    override suspend fun isCompleted(): Boolean = completed

    override suspend fun markCompleted() {
        persisted = true
        completed = true
    }
}

/**
 * The first-run overlay and the expiry strip are hosted by the real shell, not by a preview:
 * a port that is not mounted is indistinguishable from a feature that does not exist.
 */
@OptIn(ExperimentalTestApi::class)
class AuthShellIntegrationTest {

    @Composable
    private fun Host(
        onboarding: AuthOnboardingDependenciesV2?,
        accountState: AccountStateV2? = null,
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
    ) {
        val scope = rememberCoroutineScope()
        V2TestTheme(width = width, height = height) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = accountShellSources,
                feedDependencies = AccountShellFeedDependencies,
                threadDependencies = AccountShellThreadDependencies,
                libraryDependencies = AccountShellLibraryDependencies,
                inboxDependencies = AccountShellInboxDependencies,
                accountDependencies = FakeAccountDependenciesV2(emptyList()),
                accountStore = accountState?.let { state ->
                    ai.saniou.thread.v2.account.AccountStoreV2(
                        FakeAccountDependenciesV2(
                            state.accountsBySource.values.flatten(),
                        ),
                        scope,
                        initialState = state,
                    )
                },
                authOnboarding = onboarding,
            )
        }
    }

    @Test
    fun aFreshInstallShowsTheFirstRunOverlayAndGuestIsPersisted() = runComposeUiTest {
        val onboarding = FakeAuthOnboarding()
        setContent { Host(onboarding) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTagV2).assertExists()
        onNodeWithTag("onboarding-guest").performClick()
        waitForIdle()

        assertTrue(onboarding.persisted, "the guest choice is a stored decision")
        onNodeWithTag(AuthOnboardingTagV2).assertDoesNotExist()
    }

    @Test
    fun anInstallThatAlreadyDecidedNeverSeesTheOverlay() = runComposeUiTest {
        setContent { Host(FakeAuthOnboarding(completed = true)) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTagV2).assertDoesNotExist()
    }

    @Test
    fun aHostWithoutThePortNeverSeesTheOverlay() = runComposeUiTest {
        setContent { Host(onboarding = null) }
        waitForIdle()

        onNodeWithTag(AuthOnboardingTagV2).assertDoesNotExist()
    }

    @Test
    fun anExpiredCredentialShowsTheShellStripAndItsActionStartsReauth() = runComposeUiTest {
        // Real state with one refused credential and the sheet closed: the case the strip exists
        // for. Reauth is accepted from Closed, so the button is not a dead entry.
        val state = AccountStateV2(
            sources = testAccountSources,
            accountsBySource = linkedMapOf(
                "tieba" to listOf(testAccount("t1", "tieba", "旧账号", isCurrent = true)),
            ),
            selectedSourceId = "tieba",
            loaded = true,
            expired = mapOf("t1" to "登录已失效"),
        )
        setContent { Host(FakeAuthOnboarding(completed = true), accountState = state) }
        waitForIdle()

        onNodeWithTag(AuthSessionExpiryBannerTagV2).assertExists()
        onNodeWithText("「旧账号」在 贴吧 的登录已失效，需要重新登录。").assertExists()
        onNodeWithTag("session-expiry-reauth-t1").performClick()
        waitForIdle()

        // The action opens the account overlay's login surface instead of silently reusing the key.
        onNodeWithTag(ai.saniou.thread.v2.account.AccountLoginHostTagV2).assertExists()
    }

    @Test
    fun aValidSessionShowsNoStrip() = runComposeUiTest {
        val state = AccountStateV2(
            sources = testAccountSources,
            accountsBySource = linkedMapOf(
                "tieba" to listOf(testAccount("t1", "tieba", "旧账号", isCurrent = true)),
            ),
            selectedSourceId = "tieba",
            loaded = true,
        )
        setContent { Host(FakeAuthOnboarding(completed = true), accountState = state) }
        waitForIdle()

        onNodeWithTag(AuthSessionExpiryBannerTagV2).assertDoesNotExist()
    }

    @Test
    fun theLoginChoiceHandsOffToTheAccountOverlay() = runComposeUiTest {
        val onboarding = FakeAuthOnboarding()
        setContent { Host(onboarding) }
        waitForIdle()

        onNodeWithTag("onboarding-login").performClick()
        waitForIdle()
        onNodeWithTag("onboarding-source-tieba").performClick()
        waitForIdle()

        // The onboarding sheet closes and the account overlay owns the credential from here.
        onNodeWithTag(AuthOnboardingTagV2).assertDoesNotExist()
        assertTrue(onboarding.persisted)
        assertEquals(true, onboarding.completed)
    }
}