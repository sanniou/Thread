package ai.saniou.thread.feature.account

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * The login host must show the real strategy UI (not a re-implementation) and
 * keep the error visible without closing the host.
 */
@OptIn(ExperimentalTestApi::class)
class AccountLoginHostTest {

    @Composable
    private fun Host(state: AccountState) {
        TestTheme(width = 1280.dp, height = 800.dp) {
            AccountLoginHost(state = state, onEvent = {})
        }
    }

    private fun loginState(
        strategy: ai.saniou.thread.domain.model.user.LoginStrategy? = testManualStrategy,
        submitting: Boolean = false,
        error: String? = null,
    ): AccountState = loadedAccountState(
        selectedSourceId = "nmb",
        strategy = strategy,
    ).copy(
        mode = AccountSheetMode.Login,
        submitting = submitting,
        errorMessage = error,
    )

    @Test
    fun manualStrategyRendersTheManualFormInsideTheHost() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(loginState()) }
            waitForIdle()

            onNodeWithTag(AccountLoginHostTag).assertExists()
            onNodeWithText("登录").assertExists()
            onNodeWithText("A岛").assertExists()
            // The relocated manual-login dialog owns the fields and copy.
            onNodeWithText("A岛匿名版 - 饼干导入").assertExists()
        }

    @Test
    fun submittingShowsTheProgressDialogOverTheForm() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(loginState(submitting = true)) }
            waitForIdle()

            onNodeWithText("正在登录…").assertExists()
        }

    @Test
    fun aFailureShowsTheErrorWhileTheHostAndFormStayAlive() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(loginState(error = "饼干无效")) }
            waitForIdle()

            onNodeWithTag(AccountLoginHostTag).assertExists()
            onNodeWithText("登录失败").assertExists()
            onNodeWithText("饼干无效").assertExists()
            onNodeWithText("A岛匿名版 - 饼干导入").assertExists()
        }

    @Test
    fun anUnresolvedStrategyShowsThePreparingState() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(loginState(strategy = null)) }
            waitForIdle()

            onNodeWithText("正在准备登录…").assertExists()
        }
}
