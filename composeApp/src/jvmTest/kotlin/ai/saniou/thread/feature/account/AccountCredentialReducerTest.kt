package ai.saniou.thread.feature.account

import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reducer coverage for the credential lifecycle: verification after open/switch, expiry banner
 * and re-auth, the confirm-gated copy, server-side revoke, and the QR/paste import.
 *
 * Every assertion is on the transition or on the **effect payload** (the login inputs, the exact
 * account id being probed), because those are the values the store hands to the port.
 */
class AccountCredentialReducerTest {

    private val cookieStrategy = LoginStrategy.Manual(
        title = "饼干导入",
        description = "",
        fields = listOf(LoginField("cookie", "饼干", "", isMultiline = true)),
    )

    private fun manualState() = loadedAccountState(
        selectedSourceId = "nmb",
        strategy = cookieStrategy,
    )

    @Test
    fun openingVerifiesEveryCurrentAccountOnce() {
        val opened = AccountReducer.reduce(
            AccountState(sources = testAccountSources, loaded = true),
            AccountEvent.Open(),
        )
        assertTrue(opened.state.verifyOnLoad)

        val loadedState = AccountReducer.reduce(
            opened.state,
            AccountEvent.AccountsLoaded(
                listOf(
                    testAccount("t1", "tieba", "旧账号", isCurrent = true),
                    testAccount("n1", "nmb", "测试昵称", isCurrent = true),
                    testAccount("n2", "nmb", "备用昵称"),
                ),
            ),
        )

        assertEquals(
            setOf("t1", "n1"),
            loadedState.effects.filterIsInstance<AccountEffect.Verify>()
                .map { it.account.id }
                .toSet(),
        )
        assertEquals(setOf("t1", "n1"), loadedState.state.verifying)
        assertFalse(loadedState.state.verifyOnLoad)

        // A second emission (a DB write, a refresh) must not re-probe the same accounts.
        val second = AccountReducer.reduce(
            loadedState.state,
            AccountEvent.AccountsLoaded(loadedState.state.currentAccounts),
        )
        assertTrue(second.effects.isEmpty())
    }

    @Test
    fun anExpiredAnswerAddsTheBannerAndReauthOpensTheRealLogin() {
        val state = loadedAccountState().copy(verifying = setOf("n1"))

        val expired = AccountReducer.reduce(
            state,
            AccountEvent.VerificationFinished(
                "n1",
                AccountVerification.Expired("饼干无效或已失效"),
            ),
        )

        assertTrue(expired.state.isExpired("n1"))
        assertEquals("饼干无效或已失效", expired.state.expiryMessage("n1"))
        assertEquals(listOf("n1"), expired.state.expiredAccounts.map { it.id })
        assertTrue("n1" !in expired.state.verifying)

        val reauth = AccountReducer.reduce(
            expired.state,
            AccountEvent.RequestReauthenticate("n1"),
        )
        assertEquals(AccountSheetMode.Login, reauth.state.mode)
        assertEquals("n1", reauth.state.reauthFor?.id)
        assertEquals("nmb", reauth.state.selectedSourceId)
        assertEquals(AccountEffect.ResolveStrategy("nmb"), reauth.effects.single())

        // The stale row is deleted only after the new credential is stored.
        val done = AccountReducer.reduce(
            reauth.state,
            AccountEvent.LoginSucceeded(testAccount("n9", "nmb", "新登录")),
        )
        assertEquals(
            listOf("n1"),
            done.effects.filterIsInstance<AccountEffect.SignOut>().map { it.account.id },
        )
        assertEquals(AccountSheetMode.Closed, done.state.mode)
        assertFalse(done.state.isExpired("n1"))
    }

    @Test
    fun reauthWorksFromTheClosedOverlaySoTheShellBannerCanStartIt() {
        val closed = loadedAccountState().copy(
            mode = AccountSheetMode.Closed,
            expired = mapOf("n1" to "饼干无效"),
        )

        val reauth = AccountReducer.reduce(closed, AccountEvent.RequestReauthenticate("n1"))

        assertEquals(AccountSheetMode.Login, reauth.state.mode)
        assertEquals("n1", reauth.state.reauthFor?.id)
        assertEquals("nmb", reauth.state.selectedSourceId)
    }

    @Test
    fun anUnsupportedProbeIsSilentAndATransportFailureIsNotAnExpiry() {
        val unsupported = AccountReducer.reduce(
            loadedAccountState().copy(verifying = setOf("n1")),
            AccountEvent.VerificationFinished(
                "n1",
                AccountVerification.Unsupported("该来源无法校验登录状态"),
            ),
        )
        assertFalse(unsupported.state.isExpired("n1"))
        assertNull(unsupported.state.errorMessage)
        assertTrue("n1" !in unsupported.state.verifying)

        val failed = AccountReducer.reduce(
            loadedAccountState().copy(verifying = setOf("n1")),
            AccountEvent.VerificationFinished("n1", AccountVerification.Failed("超时")),
        )
        assertFalse(failed.state.isExpired("n1"), "a dead tunnel is not an expired credential")
        assertEquals("无法确认登录状态：超时", failed.state.errorMessage)
    }

    @Test
    fun switchingVerifiesTheAccountThatWasJustSelected() {
        val requested = AccountReducer.reduce(loadedAccountState(), AccountEvent.RequestSwitch("n2"))
        val confirmed = AccountReducer.reduce(requested.state, AccountEvent.ConfirmSwitch)
        assertEquals("n2", (confirmed.effects.single() as AccountEffect.Switch).account.id)
        assertEquals(setOf("n2"), confirmed.state.verifying)

        val succeeded = AccountReducer.reduce(confirmed.state, AccountEvent.SwitchSucceeded("n2"))
        val verify = succeeded.effects.single()
        assertIs<AccountEffect.Verify>(verify)
        assertEquals("n2", verify.account.id)
        assertEquals("nmb", verify.account.sourceId)
    }

    @Test
    fun copyIsGatedByAConfirmAndTheSecretIsClearedAfterTheWrite() {
        val requested = AccountReducer.reduce(
            manualState(),
            AccountEvent.RequestCredentialCopy("n1"),
        )
        assertEquals("n1", requested.state.copyTarget?.id)
        assertTrue(requested.effects.isEmpty(), "nothing may be read before the warning is accepted")

        val confirmed = AccountReducer.reduce(requested.state, AccountEvent.ConfirmCredentialCopy)
        assertEquals("n1", (confirmed.effects.single() as AccountEffect.LoadCredential).account.id)
        assertNull(confirmed.state.copyTarget)

        val loaded = AccountReducer.reduce(
            confirmed.state,
            AccountEvent.CredentialLoaded("n1", "raw-cookie-value"),
        )
        assertEquals("raw-cookie-value", loaded.state.pendingCopy)

        val handled = AccountReducer.reduce(loaded.state, AccountEvent.CopyHandled)
        assertNull(handled.state.pendingCopy)
        assertEquals(COPY_NOTICE, handled.state.notice)

        val cancelled = AccountReducer.reduce(requested.state, AccountEvent.CancelCredentialCopy)
        assertNull(cancelled.state.copyTarget)
    }

    @Test
    fun anEmptyCredentialIsAnErrorNotACopiedSecret() {
        val loaded = AccountReducer.reduce(
            manualState(),
            AccountEvent.CredentialLoaded("n1", "  "),
        )
        assertNull(loaded.state.pendingCopy)
        assertEquals("该账户没有可复制的凭据", loaded.state.errorMessage)
    }

    @Test
    fun revokeIsOnlyOfferedForSourcesThatDeclareIt() {
        val refused = AccountReducer.reduce(manualState(), AccountEvent.RequestRevoke("n1"))
        assertNull(refused.state.revokeTarget)
        assertEquals("该来源不支持在站点注销凭据", refused.state.errorMessage)

        val revocable = manualState().copy(
            sources = testAccountSources.map { it.copy(supportsRevoke = it.id == "nmb") },
        )
        val requested = AccountReducer.reduce(revocable, AccountEvent.RequestRevoke("n1"))
        assertEquals("n1", requested.state.revokeTarget?.id)

        val confirmed = AccountReducer.reduce(requested.state, AccountEvent.ConfirmRevoke)
        assertEquals("n1", (confirmed.effects.single() as AccountEffect.Revoke).account.id)
        assertNull(confirmed.state.revokeTarget)

        val succeeded = AccountReducer.reduce(confirmed.state, AccountEvent.RevokeSucceeded("n1"))
        assertTrue(succeeded.state.notice.orEmpty().startsWith("已在站点注销"))
        assertEquals(2, succeeded.state.accountsFor("nmb").size, "the local row is not removed here")
    }

    @Test
    fun qrImportTurnsThePastedPayloadIntoTheExactLoginInputs() {
        val started = AccountReducer.reduce(manualState(), AccountEvent.StartQrImport)
        assertEquals("nmb", started.state.qrImport?.sourceId)

        val typed = AccountReducer.reduce(
            started.state,
            AccountEvent.QrDraftChanged("""{"name":"小号","cookie":"abc123"}"""),
        )
        val submitted = AccountReducer.reduce(typed.state, AccountEvent.SubmitQrImport)

        val effect = assertIs<AccountEffect.QrImport>(submitted.effects.single())
        assertEquals("nmb", effect.sourceId)
        assertEquals(mapOf("cookie" to "abc123", "alias" to "小号"), effect.inputs)
        assertTrue(submitted.state.qrImport?.submitting == true)

        val rejected = AccountReducer.reduce(
            submitted.state,
            AccountEvent.QrImportRejected("饼干无效或已失效"),
        )
        assertEquals("饼干无效或已失效", rejected.state.qrImport?.error)
        assertFalse(rejected.state.qrImport?.submitting == true)
    }

    @Test
    fun qrImportRejectsAnythingThatIsNotTheDocumentedPayload() {
        val started = AccountReducer.reduce(
            manualState(),
            AccountEvent.StartQrImport,
        )
        val typed = AccountReducer.reduce(started.state, AccountEvent.QrDraftChanged("abc123"))
        val submitted = AccountReducer.reduce(typed.state, AccountEvent.SubmitQrImport)

        assertTrue(submitted.effects.isEmpty())
        assertTrue(submitted.state.qrImport?.error.orEmpty().contains("JSON"))
    }

    @Test
    fun qrImportIsNotOfferedForAWebViewSource() {
        val webview = loadedAccountState(
            selectedSourceId = "tieba",
            strategy = testWebViewStrategy,
        )

        val reduction = AccountReducer.reduce(webview, AccountEvent.StartQrImport)

        assertNull(reduction.state.qrImport)
        assertEquals("该来源不支持二维码导入", reduction.state.errorMessage)
    }
}
