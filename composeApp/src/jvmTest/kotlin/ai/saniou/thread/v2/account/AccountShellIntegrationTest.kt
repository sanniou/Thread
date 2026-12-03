package ai.saniou.thread.v2.account

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.testHomeState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * End-to-end shell wiring: the real repository flow fills `chrome.account`, the
 * avatar opens the app-level sheet from every menu command, and the sign-out
 * command lands on the destructive confirm (never an immediate delete).
 */
@OptIn(ExperimentalTestApi::class)
class AccountShellIntegrationTest {

    private val accounts = listOf(
        testAccount("t1", "tieba", "旧账号", detail = "UID 41", isCurrent = true),
        testAccount("n1", "nmb", "测试昵称", detail = "UID 7", isCurrent = true),
    )

    @Composable
    private fun Host(
        accountDependencies: FakeAccountDependenciesV2,
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
    ) {
        V2TestTheme(width = width, height = height) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = accountShellSources,
                feedDependencies = AccountShellFeedDependencies,
                threadDependencies = AccountShellThreadDependencies,
                libraryDependencies = AccountShellLibraryDependencies,
                inboxDependencies = AccountShellInboxDependencies,
                accountDependencies = accountDependencies,
            )
        }
    }

    @Test
    fun theCurrentAccountShowsInChromeAndManageOpensTheSheet() = runComposeUiTest {
        val dependencies = FakeAccountDependenciesV2(accounts)
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithTag("workbench-account-menu").assertExists()
        onNodeWithContentDescription("账户: 旧账号").assertExists()

        onNodeWithTag("workbench-account-menu").performClick()
        waitForIdle()
        onNodeWithText("管理账户").performClick()
        waitForIdle()

        onNodeWithTag(AccountSheetTagV2).assertExists()
        onNodeWithTag("account-row-t1").assertExists()
        onNodeWithText("当前").assertExists()
        onNodeWithText("UID 41").assertExists()
    }

    @Test
    fun theSignOutCommandOpensTheConfirmInsteadOfDeleting() = runComposeUiTest {
        val dependencies = FakeAccountDependenciesV2(accounts)
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithTag("workbench-account-menu").performClick()
        waitForIdle()
        onNodeWithText("退出登录").performClick()
        waitForIdle()

        onNodeWithText("退出登录？").assertExists()
        onNodeWithTag("account-sign-out-confirm").assertExists()
    }

    @Test
    fun phoneListHeaderExposesTheAccountEntry() = runDesktopComposeUiTest(width = 390, height = 844) {
        val dependencies = FakeAccountDependenciesV2(accounts)
        setContent { Host(dependencies, width = 390.dp, height = 844.dp) }
        waitForIdle()

        onNodeWithContentDescription("账户: 旧账号").assertExists()
        onNodeWithContentDescription("账户: 旧账号").performClick()
        waitForIdle()

        onNodeWithTag(AccountSheetTagV2).assertExists()
        onNodeWithTag("account-row-t1").assertExists()
    }

    @Test
    fun aFreshInstallCanOpenTheSheetFromTheListHeader() = runComposeUiTest {
        val dependencies = FakeAccountDependenciesV2(emptyList())
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithContentDescription("账户").assertExists()
        onNodeWithContentDescription("账户").performClick()
        waitForIdle()

        onNodeWithTag(AccountSheetTagV2).assertExists()
        onNodeWithTag("account-empty").assertExists()
        onNodeWithTag("account-login").assertExists()
    }

    @Test
    fun noAccountLeavesTheChromeWithoutAnAvatar() = runComposeUiTest {
        val dependencies = FakeAccountDependenciesV2(emptyList())
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithTag("workbench-account-menu").assertDoesNotExist()
    }
}
