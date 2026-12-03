package ai.saniou.thread.v2.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountReducerV2Test {

    private val loaded = loadedAccountState()

    @Test
    fun sourcesLoadSelectsTheFirstSourceAndResolvesItsStrategy() {
        val opened = AccountReducerV2.reduce(AccountStateV2(), AccountEventV2.Open())
        assertEquals(AccountSheetModeV2.List, opened.state.mode)
        assertTrue(opened.effects.contains(AccountEffectV2.RefreshSources))
        assertTrue(opened.effects.contains(AccountEffectV2.RefreshAccounts))

        val seeded = AccountReducerV2.reduce(opened.state, AccountEventV2.SourcesLoaded(testAccountSources))
        assertEquals("tieba", seeded.state.selectedSourceId)
        assertEquals(AccountEffectV2.ResolveStrategy("tieba"), seeded.effects.single())

        val strategy = AccountReducerV2.reduce(
            seeded.state,
            AccountEventV2.StrategyLoaded("tieba", testWebViewStrategy),
        )
        assertEquals(testWebViewStrategy, strategy.state.loginStrategy)
    }

    @Test
    fun accountsLoadGroupsBySourceAndExposesTheCurrentAccount() {
        val reduction = AccountReducerV2.reduce(
            loaded,
            AccountEventV2.AccountsLoaded(
                listOf(
                    testAccount("t1", "tieba", "旧账号", isCurrent = true),
                    testAccount("n1", "nmb", "测试昵称", isCurrent = true),
                    testAccount("n2", "nmb", "备用昵称"),
                ),
            ),
        )

        assertTrue(reduction.state.loaded)
        assertEquals(listOf("t1"), reduction.state.accountsFor("tieba").map { it.id })
        assertEquals(listOf("n1", "n2"), reduction.state.accountsFor("nmb").map { it.id })
        assertEquals("t1", reduction.state.selectedCurrentAccount?.id)
        assertEquals(setOf("t1", "n1"), reduction.state.currentAccounts.map { it.id }.toSet())
    }

    @Test
    fun sourceTabsSwitchSelectionClearStrategyAndErrorAndResolveTheNewStrategy() {
        val withError = loaded.copy(errorMessage = "上一条错误")
        val reduction = AccountReducerV2.reduce(withError, AccountEventV2.SelectSource("nmb"))

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertNull(reduction.state.errorMessage)
        assertNull(reduction.state.loginStrategy)
        assertEquals(AccountEffectV2.ResolveStrategy("nmb"), reduction.effects.single())
        assertEquals(listOf("n1", "n2"), reduction.state.selectedAccounts.map { it.id })
    }

    @Test
    fun switchingIsOptimisticAndRollsBackWhenThePortFails() {
        val requested = AccountReducerV2.reduce(loaded, AccountEventV2.RequestSwitch("n2"))
        assertEquals("n2", requested.state.pendingSwitch?.id)

        val confirmed = AccountReducerV2.reduce(requested.state, AccountEventV2.ConfirmSwitch)
        assertEquals("nmb", confirmed.state.selectedSourceId)
        assertEquals("n2", confirmed.state.currentAccountFor("nmb")?.id)
        assertFalse(confirmed.state.selectedAccounts.first { it.id == "n1" }.isCurrent)
        assertEquals("n2", (confirmed.effects.single() as AccountEffectV2.Switch).account.id)

        val failed = AccountReducerV2.reduce(
            confirmed.state,
            AccountEventV2.SwitchFailed("网络错误"),
        )
        assertEquals("n1", failed.state.currentAccountFor("nmb")?.id)
        assertFalse(failed.state.selectedAccounts.first { it.id == "n2" }.isCurrent)
        assertNull(failed.state.lastSwitch)
        assertEquals("网络错误", failed.state.errorMessage)
    }

    @Test
    fun switchingToTheCurrentAccountIsIgnored() {
        val reduction = AccountReducerV2.reduce(loaded, AccountEventV2.RequestSwitch("t1"))
        assertNull(reduction.state.pendingSwitch)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun signOutRequiresConfirmationAndRestoresTheRowWhenItFails() {
        val requested = AccountReducerV2.reduce(loaded, AccountEventV2.RequestSignOut("t1"))
        assertEquals("t1", requested.state.pendingSignOut?.id)
        // Nothing is deleted until the confirm.
        assertEquals(1, requested.state.accountsFor("tieba").size)

        val confirmed = AccountReducerV2.reduce(requested.state, AccountEventV2.ConfirmSignOut)
        assertTrue(confirmed.state.accountsFor("tieba").isEmpty())
        assertEquals(0, confirmed.state.lastRemoved?.index)
        assertEquals("t1", (confirmed.effects.single() as AccountEffectV2.SignOut).account.id)

        val failed = AccountReducerV2.reduce(
            confirmed.state,
            AccountEventV2.SignOutFailed("凭据仍在"),
        )
        assertEquals(listOf("t1"), failed.state.accountsFor("tieba").map { it.id })
        assertTrue(failed.state.accountsFor("tieba").single().isCurrent)
        assertEquals("凭据仍在", failed.state.errorMessage)
    }

    @Test
    fun signOutCommandOpensTheSheetOnThePrefilledConfirm() {
        val reduction = AccountReducerV2.reduce(
            loaded.copy(mode = AccountSheetModeV2.Closed),
            AccountEventV2.Open(sourceId = "tieba", focus = AccountFocusV2.SignOut),
        )
        assertEquals(AccountSheetModeV2.List, reduction.state.mode)
        assertEquals("t1", reduction.state.pendingSignOut?.id)
    }

    @Test
    fun loginSuccessClosesTheSheetAndAsksForAFreshAccountRead() {
        val started = AccountReducerV2.reduce(
            loaded.copy(loginStrategy = testWebViewStrategy),
            AccountEventV2.StartLogin,
        )
        assertEquals(AccountSheetModeV2.Login, started.state.mode)

        val submitted = AccountReducerV2.reduce(
            started.state,
            AccountEventV2.SubmitLogin(mapOf("cookie" to "abc")),
        )
        assertTrue(submitted.state.submitting)
        val login = submitted.effects.single() as AccountEffectV2.Login
        assertEquals("tieba", login.sourceId)
        assertEquals(mapOf("cookie" to "abc"), login.inputs)

        val succeeded = AccountReducerV2.reduce(
            submitted.state,
            AccountEventV2.LoginSucceeded(testAccount("t9", "tieba", "新账号", isCurrent = true)),
        )
        assertEquals(AccountSheetModeV2.Closed, succeeded.state.mode)
        assertFalse(succeeded.state.submitting)
        assertTrue(succeeded.effects.contains(AccountEffectV2.RefreshAccounts))
    }

    @Test
    fun loginFailureKeepsTheLoginSurfaceOpenWithTheError() {
        val started = AccountReducerV2.reduce(
            loaded.copy(loginStrategy = testManualStrategy),
            AccountEventV2.StartLogin,
        )
        val submitted = AccountReducerV2.reduce(
            started.state,
            AccountEventV2.SubmitLogin(emptyMap()),
        )
        val failed = AccountReducerV2.reduce(
            submitted.state,
            AccountEventV2.LoginFailed("饼干无效"),
        )

        assertEquals(AccountSheetModeV2.Login, failed.state.mode)
        assertFalse(failed.state.submitting)
        assertEquals("饼干无效", failed.state.errorMessage)
    }

    @Test
    fun startLoginWithoutAResolvedStrategyStillOpensTheHostAndAsksForIt() {
        val reduction = AccountReducerV2.reduce(
            loaded.copy(loginStrategy = null),
            AccountEventV2.StartLogin,
        )
        assertEquals(AccountSheetModeV2.Login, reduction.state.mode)
        assertEquals(AccountEffectV2.ResolveStrategy("tieba"), reduction.effects.single())
    }

    @Test
    fun startLoginOnASourceWithoutLoginCapabilityShowsAnError() {
        val state = loaded.copy(
            sources = loaded.sources.map {
                if (it.id == "tieba") it.copy(supportsLogin = false) else it
            },
        )
        val reduction = AccountReducerV2.reduce(state, AccountEventV2.StartLogin)
        assertEquals(AccountSheetModeV2.List, reduction.state.mode)
        assertEquals("该来源暂不支持登录", reduction.state.errorMessage)
    }

    @Test
    fun repeatedSubmitWhileSubmittingDoesNothing() {
        val submitting = loaded.copy(
            mode = AccountSheetModeV2.Login,
            submitting = true,
            loginStrategy = testWebViewStrategy,
        )
        val reduction = AccountReducerV2.reduce(
            submitting,
            AccountEventV2.SubmitLogin(emptyMap()),
        )
        assertEquals(submitting, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun closeClearsTransientStateBackToClosed() {
        val open = loaded.copy(
            errorMessage = "错误",
            pendingSignOut = testAccount("t1", "tieba", "旧账号", isCurrent = true),
            submitting = true,
            lastRemoved = RemovedAccountV2("tieba", 0, testAccount("t1", "tieba", "旧账号")),
        )
        val closed = AccountReducerV2.reduce(open, AccountEventV2.Close)
        assertEquals(AccountSheetModeV2.Closed, closed.state.mode)
        assertNull(closed.state.errorMessage)
        assertNull(closed.state.pendingSignOut)
        assertNull(closed.state.lastRemoved)
        assertFalse(closed.state.submitting)
    }

    @Test
    fun accountsLoadedKeepsObservedDataAuthoritativeOverOptimism() {
        val optimistic = loaded.copy(
            accountsBySource = loaded.accountsBySource + (
                "tieba" to listOf(
                    testAccount("t1", "tieba", "旧账号", isCurrent = false),
                    testAccount("t2", "tieba", "新账号", isCurrent = true),
                )
                ),
        )
        val reduction = AccountReducerV2.reduce(
            optimistic,
            AccountEventV2.AccountsLoaded(
                listOf(testAccount("t1", "tieba", "旧账号", isCurrent = true)),
            ),
        )
        assertEquals(listOf("t1"), reduction.state.accountsFor("tieba").map { it.id })
        assertNotNull(reduction.state.currentAccountFor("tieba"))
    }
}
