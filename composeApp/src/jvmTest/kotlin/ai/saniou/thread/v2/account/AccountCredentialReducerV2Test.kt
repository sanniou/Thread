package ai.saniou.thread.v2.account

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
class AccountCredentialReducerV2Test {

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
        val opened = AccountReducerV2.reduce(
            AccountStateV2(sources = testAccountSources, loaded = true),
            AccountEventV2.Open(),
        )
        assertTrue(opened.state.verifyOnLoad)

        val loadedState = AccountReducerV2.reduce(
            opened.state,
            AccountEventV2.AccountsLoaded(
                listOf(
                    testAccount("t1", "tieba", "旧账号", isCurrent = true),
                    testAccount("n1", "nmb", "测试昵称", isCurrent = true),
                    testAccount("n2", "nmb", "备用昵称"),
                ),
            ),
        )

        assertEquals(
            setOf("t1", "n1"),
            loadedState.effects.filterIsInstance<AccountEffectV2.Verify>()
                .map { it.account.id }
                .toSet(),
        )
        assertEquals(setOf("t1", "n1"), loadedState.state.verifying)
        assertFalse(loadedState.state.verifyOnLoad)

        // A second emission (a DB write, a refresh) must not re-probe the same accounts.
        val second = AccountReducerV2.reduce(
            loadedState.state,
            AccountEventV2.AccountsLoaded(loadedState.state.currentAccounts),
        )
        assertTrue(second.effects.isEmpty())
    }

    @Test
    fun anExpiredAnswerAddsTheBannerAndReauthOpensTheRealLogin() {
        val state = loadedAccountState().copy(verifying = setOf("n1"))

        val expired = AccountReducerV2.reduce(
            state,
            AccountEventV2.VerificationFinished(
                "n1",
                AccountVerificationV2.Expired("饼干无效或已失效"),
            ),
        )

        assertTrue(expired.state.isExpired("n1"))
        assertEquals("饼干无效或已失效", expired.state.expiryMessage("n1"))
        assertEquals(listOf("n1"), expired.state.expiredAccounts.map { it.id })
        assertTrue("n1" !in expired.state.verifying)

        val reauth = AccountReducerV2.reduce(
            expired.state,
            AccountEventV2.RequestReauthenticate("n1"),
        )
        assertEquals(AccountSheetModeV2.Login, reauth.state.mode)
        assertEquals("n1", reauth.state.reauthFor?.id)
        assertEquals("nmb", reauth.state.selectedSourceId)
        assertEquals(AccountEffectV2.ResolveStrategy("nmb"), reauth.effects.single())

        // The stale row is deleted only after the new credential is stored.
        val done = AccountReducerV2.reduce(
            reauth.state,
            AccountEventV2.LoginSucceeded(testAccount("n9", "nmb", "新登录")),
        )
        assertEquals(
            listOf("n1"),
            done.effects.filterIsInstance<AccountEffectV2.SignOut>().map { it.account.id },
        )
        assertEquals(AccountSheetModeV2.Closed, done.state.mode)
        assertFalse(done.state.isExpired("n1"))
    }

    @Test
    fun reauthWorksFromTheClosedOverlaySoTheShellBannerCanStartIt() {
        val closed = loadedAccountState().copy(
            mode = AccountSheetModeV2.Closed,
            expired = mapOf("n1" to "饼干无效"),
        )

        val reauth = AccountReducerV2.reduce(closed, AccountEventV2.RequestReauthenticate("n1"))

        assertEquals(AccountSheetModeV2.Login, reauth.state.mode)
        assertEquals("n1", reauth.state.reauthFor?.id)
        assertEquals("nmb", reauth.state.selectedSourceId)
    }

    @Test
    fun anUnsupportedProbeIsSilentAndATransportFailureIsNotAnExpiry() {
        val unsupported = AccountReducerV2.reduce(
            loadedAccountState().copy(verifying = setOf("n1")),
            AccountEventV2.VerificationFinished(
                "n1",
                AccountVerificationV2.Unsupported("该来源无法校验登录状态"),
            ),
        )
        assertFalse(unsupported.state.isExpired("n1"))
        assertNull(unsupported.state.errorMessage)
        assertTrue("n1" !in unsupported.state.verifying)

        val failed = AccountReducerV2.reduce(
            loadedAccountState().copy(verifying = setOf("n1")),
            AccountEventV2.VerificationFinished("n1", AccountVerificationV2.Failed("超时")),
        )
        assertFalse(failed.state.isExpired("n1"), "a dead tunnel is not an expired credential")
        assertEquals("无法确认登录状态：超时", failed.state.errorMessage)
    }

    @Test
    fun switchingVerifiesTheAccountThatWasJustSelected() {
        val requested = AccountReducerV2.reduce(loadedAccountState(), AccountEventV2.RequestSwitch("n2"))
        val confirmed = AccountReducerV2.reduce(requested.state, AccountEventV2.ConfirmSwitch)
        assertEquals("n2", (confirmed.effects.single() as AccountEffectV2.Switch).account.id)
        assertEquals(setOf("n2"), confirmed.state.verifying)

        val succeeded = AccountReducerV2.reduce(confirmed.state, AccountEventV2.SwitchSucceeded("n2"))
        val verify = succeeded.effects.single()
        assertIs<AccountEffectV2.Verify>(verify)
        assertEquals("n2", verify.account.id)
        assertEquals("nmb", verify.account.sourceId)
    }

    @Test
    fun copyIsGatedByAConfirmAndTheSecretIsClearedAfterTheWrite() {
        val requested = AccountReducerV2.reduce(
            manualState(),
            AccountEventV2.RequestCredentialCopy("n1"),
        )
        assertEquals("n1", requested.state.copyTarget?.id)
        assertTrue(requested.effects.isEmpty(), "nothing may be read before the warning is accepted")

        val confirmed = AccountReducerV2.reduce(requested.state, AccountEventV2.ConfirmCredentialCopy)
        assertEquals("n1", (confirmed.effects.single() as AccountEffectV2.LoadCredential).account.id)
        assertNull(confirmed.state.copyTarget)

        val loaded = AccountReducerV2.reduce(
            confirmed.state,
            AccountEventV2.CredentialLoaded("n1", "raw-cookie-value"),
        )
        assertEquals("raw-cookie-value", loaded.state.pendingCopy)

        val handled = AccountReducerV2.reduce(loaded.state, AccountEventV2.CopyHandled)
        assertNull(handled.state.pendingCopy)
        assertEquals(COPY_NOTICE, handled.state.notice)

        val cancelled = AccountReducerV2.reduce(requested.state, AccountEventV2.CancelCredentialCopy)
        assertNull(cancelled.state.copyTarget)
    }

    @Test
    fun anEmptyCredentialIsAnErrorNotACopiedSecret() {
        val loaded = AccountReducerV2.reduce(
            manualState(),
            AccountEventV2.CredentialLoaded("n1", "  "),
        )
        assertNull(loaded.state.pendingCopy)
        assertEquals("该账户没有可复制的凭据", loaded.state.errorMessage)
    }

    @Test
    fun revokeIsOnlyOfferedForSourcesThatDeclareIt() {
        val refused = AccountReducerV2.reduce(manualState(), AccountEventV2.RequestRevoke("n1"))
        assertNull(refused.state.revokeTarget)
        assertEquals("该来源不支持在站点注销凭据", refused.state.errorMessage)

        val revocable = manualState().copy(
            sources = testAccountSources.map { it.copy(supportsRevoke = it.id == "nmb") },
        )
        val requested = AccountReducerV2.reduce(revocable, AccountEventV2.RequestRevoke("n1"))
        assertEquals("n1", requested.state.revokeTarget?.id)

        val confirmed = AccountReducerV2.reduce(requested.state, AccountEventV2.ConfirmRevoke)
        assertEquals("n1", (confirmed.effects.single() as AccountEffectV2.Revoke).account.id)
        assertNull(confirmed.state.revokeTarget)

        val succeeded = AccountReducerV2.reduce(confirmed.state, AccountEventV2.RevokeSucceeded("n1"))
        assertTrue(succeeded.state.notice.orEmpty().startsWith("已在站点注销"))
        assertEquals(2, succeeded.state.accountsFor("nmb").size, "the local row is not removed here")
    }

    @Test
    fun qrImportTurnsThePastedPayloadIntoTheExactLoginInputs() {
        val started = AccountReducerV2.reduce(manualState(), AccountEventV2.StartQrImport)
        assertEquals("nmb", started.state.qrImport?.sourceId)

        val typed = AccountReducerV2.reduce(
            started.state,
            AccountEventV2.QrDraftChanged("""{"name":"小号","cookie":"abc123"}"""),
        )
        val submitted = AccountReducerV2.reduce(typed.state, AccountEventV2.SubmitQrImport)

        val effect = assertIs<AccountEffectV2.QrImport>(submitted.effects.single())
        assertEquals("nmb", effect.sourceId)
        assertEquals(mapOf("cookie" to "abc123", "alias" to "小号"), effect.inputs)
        assertTrue(submitted.state.qrImport?.submitting == true)

        val rejected = AccountReducerV2.reduce(
            submitted.state,
            AccountEventV2.QrImportRejected("饼干无效或已失效"),
        )
        assertEquals("饼干无效或已失效", rejected.state.qrImport?.error)
        assertFalse(rejected.state.qrImport?.submitting == true)
    }

    @Test
    fun qrImportRejectsAnythingThatIsNotTheDocumentedPayload() {
        val started = AccountReducerV2.reduce(
            manualState(),
            AccountEventV2.StartQrImport,
        )
        val typed = AccountReducerV2.reduce(started.state, AccountEventV2.QrDraftChanged("abc123"))
        val submitted = AccountReducerV2.reduce(typed.state, AccountEventV2.SubmitQrImport)

        assertTrue(submitted.effects.isEmpty())
        assertTrue(submitted.state.qrImport?.error.orEmpty().contains("JSON"))
    }

    @Test
    fun qrImportIsNotOfferedForAWebViewSource() {
        val webview = loadedAccountState(
            selectedSourceId = "tieba",
            strategy = testWebViewStrategy,
        )

        val reduction = AccountReducerV2.reduce(webview, AccountEventV2.StartQrImport)

        assertNull(reduction.state.qrImport)
        assertEquals("该来源不支持二维码导入", reduction.state.errorMessage)
    }
}
