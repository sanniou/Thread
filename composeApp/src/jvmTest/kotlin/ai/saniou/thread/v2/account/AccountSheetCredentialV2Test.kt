package ai.saniou.thread.v2.account

import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.auth.AuthSessionExpiryBannerTagV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Render proofs for the credential surfaces added to the account sheet.
 *
 * They are structural, not pixel goldens: each test asserts that the control exists for the state
 * that owns it, that it is absent for states where the capability does not exist (a WebView source
 * has no cookie payload), and that pressing it dispatches the event the store acts on.
 */
@OptIn(ExperimentalTestApi::class)
class AccountSheetCredentialV2Test {

    private val cookieStrategy = LoginStrategy.Manual(
        title = "饼干导入",
        description = "",
        fields = listOf(LoginField("cookie", "饼干", "", isMultiline = true)),
    )

    private val events = mutableListOf<AccountEventV2>()

    @Composable
    private fun Host(state: AccountStateV2) {
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            AccountSheetV2(state = state, onEvent = { events += it })
        }
    }

    @Test
    fun anExpiredAccountShowsTheBannerBadgeAndReauthAction() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    loadedAccountState(selectedSourceId = "nmb").copy(
                        expired = mapOf("n1" to "饼干无效或已失效"),
                        verifying = emptySet(),
                    ),
                )
            }
            waitForIdle()

            onNodeWithTag(AuthSessionExpiryBannerTagV2).assertExists()
            // One badge in the banner, one on the expired row.
            onAllNodesWithText("登录失效").assertCountEquals(2)
            // The message is the banner's explanation and the expired row's meta line.
            onAllNodesWithText("饼干无效或已失效").assertCountEquals(2)
            onNodeWithText("重新登录 A岛").assertExists()

            onNodeWithTag("account-reauth-n1").assertExists()
            onNodeWithTag("account-reauth-n1").performClick()
            assertEquals(1, events.size)
            assertEquals(AccountEventV2.RequestReauthenticate("n1"), events.single())
        }

    @Test
    fun aValidCredentialShowsNoBanner() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host(loadedAccountState()) }
        waitForIdle()

        onNodeWithTag(AuthSessionExpiryBannerTagV2).assertDoesNotExist()
        onAllNodesWithText("登录失效").assertCountEquals(0)
    }

    @Test
    fun theQrEntryExistsOnlyForCookieImportSources() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    loadedAccountState(selectedSourceId = "nmb", strategy = cookieStrategy),
                )
            }
            waitForIdle()
            onNodeWithTag("account-qr-import-open").assertExists()
        }

    @Test
    fun aWebViewSourceHasNoQrEntry() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent {
            Host(loadedAccountState(selectedSourceId = "tieba", strategy = testWebViewStrategy))
        }
        waitForIdle()

        onNodeWithTag("account-qr-import-open").assertDoesNotExist()
    }

    @Test
    fun theQrSheetShowsTheContractAndItsNamedError() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    loadedAccountState(selectedSourceId = "nmb", strategy = cookieStrategy).copy(
                        qrImport = AccountQrImportV2(
                            sourceId = "nmb",
                            draft = "abc123",
                            error = "二维码内容不是 {\"name\":…,\"cookie\":…} JSON",
                        ),
                    ),
                )
            }
            waitForIdle()

            onNodeWithTag(AccountQrImportTagV2).assertExists()
            onNodeWithTag("account-qr-submit").assertExists()
            onNodeWithTag("account-qr-paste").assertExists()
            onNodeWithText("二维码内容不是 {\"name\":…,\"cookie\":…} JSON").assertExists()
        }

    @Test
    fun theCopyConfirmWarnsBeforeReadingAnything() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(loadedAccountState().copy(copyTarget = testAccount("n1", "nmb", "测试昵称")))
            }
            waitForIdle()

            onNodeWithText("复制登录凭据？").assertExists()
            onNodeWithTag("account-copy-confirm").assertExists()
            onNodeWithTag("account-copy-confirm").performClick()
            assertEquals(AccountEventV2.ConfirmCredentialCopy, events.single())
        }

    @Test
    fun theRevokeConfirmExplainsTheServerSideEffect() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(loadedAccountState().copy(revokeTarget = testAccount("n1", "nmb", "测试昵称")))
            }
            waitForIdle()

            onNodeWithText("在站点注销凭据？").assertExists()
            onNodeWithTag("account-revoke-confirm").performClick()
            assertEquals(AccountEventV2.ConfirmRevoke, events.single())
        }

    @Test
    fun theCopiedNoticeIsShownAfterTheWrite() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(loadedAccountState().copy(notice = COPY_NOTICE)) }
            waitForIdle()

            onNodeWithTag("account-notice").assertExists()
            onNodeWithText(COPY_NOTICE).assertExists()
        }
}
