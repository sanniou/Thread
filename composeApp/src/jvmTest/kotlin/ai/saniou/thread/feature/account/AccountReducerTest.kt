package ai.saniou.thread.feature.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountReducerTest {

    private val loaded = loadedAccountState()

    @Test
    fun sourcesLoadSelectsTheFirstSourceAndResolvesItsStrategy() {
        val opened = AccountReducer.reduce(AccountState(), AccountEvent.Open())
        assertEquals(AccountSheetMode.List, opened.state.mode)
        assertTrue(opened.effects.contains(AccountEffect.RefreshSources))
        assertTrue(opened.effects.contains(AccountEffect.RefreshAccounts))

        val seeded = AccountReducer.reduce(opened.state, AccountEvent.SourcesLoaded(testAccountSources))
        assertEquals("tieba", seeded.state.selectedSourceId)
        assertEquals(AccountEffect.ResolveStrategy("tieba"), seeded.effects.single())

        val strategy = AccountReducer.reduce(
            seeded.state,
            AccountEvent.StrategyLoaded("tieba", testWebViewStrategy),
        )
        assertEquals(testWebViewStrategy, strategy.state.loginStrategy)
    }

    @Test
    fun accountsLoadGroupsBySourceAndExposesTheCurrentAccount() {
        val reduction = AccountReducer.reduce(
            loaded,
            AccountEvent.AccountsLoaded(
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
        val reduction = AccountReducer.reduce(withError, AccountEvent.SelectSource("nmb"))

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertNull(reduction.state.errorMessage)
        assertNull(reduction.state.loginStrategy)
        assertEquals(AccountEffect.ResolveStrategy("nmb"), reduction.effects.single())
        assertEquals(listOf("n1", "n2"), reduction.state.selectedAccounts.map { it.id })
    }

    @Test
    fun switchingIsOptimisticAndRollsBackWhenThePortFails() {
        val requested = AccountReducer.reduce(loaded, AccountEvent.RequestSwitch("n2"))
        assertEquals("n2", requested.state.pendingSwitch?.id)

        val confirmed = AccountReducer.reduce(requested.state, AccountEvent.ConfirmSwitch)
        assertEquals("nmb", confirmed.state.selectedSourceId)
        assertEquals("n2", confirmed.state.currentAccountFor("nmb")?.id)
        assertFalse(confirmed.state.selectedAccounts.first { it.id == "n1" }.isCurrent)
        assertEquals("n2", (confirmed.effects.single() as AccountEffect.Switch).account.id)

        val failed = AccountReducer.reduce(
            confirmed.state,
            AccountEvent.SwitchFailed("网络错误"),
        )
        assertEquals("n1", failed.state.currentAccountFor("nmb")?.id)
        assertFalse(failed.state.selectedAccounts.first { it.id == "n2" }.isCurrent)
        assertNull(failed.state.lastSwitch)
        assertEquals("网络错误", failed.state.errorMessage)
    }

    @Test
    fun switchingToTheCurrentAccountIsIgnored() {
        val reduction = AccountReducer.reduce(loaded, AccountEvent.RequestSwitch("t1"))
        assertNull(reduction.state.pendingSwitch)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun signOutRequiresConfirmationAndRestoresTheRowWhenItFails() {
        val requested = AccountReducer.reduce(loaded, AccountEvent.RequestSignOut("t1"))
        assertEquals("t1", requested.state.pendingSignOut?.id)
        // Nothing is deleted until the confirm.
        assertEquals(1, requested.state.accountsFor("tieba").size)

        val confirmed = AccountReducer.reduce(requested.state, AccountEvent.ConfirmSignOut)
        assertTrue(confirmed.state.accountsFor("tieba").isEmpty())
        assertEquals(0, confirmed.state.lastRemoved?.index)
        assertEquals("t1", (confirmed.effects.single() as AccountEffect.SignOut).account.id)

        val failed = AccountReducer.reduce(
            confirmed.state,
            AccountEvent.SignOutFailed("凭据仍在"),
        )
        assertEquals(listOf("t1"), failed.state.accountsFor("tieba").map { it.id })
        assertTrue(failed.state.accountsFor("tieba").single().isCurrent)
        assertEquals("凭据仍在", failed.state.errorMessage)
    }

    @Test
    fun signOutCommandOpensTheSheetOnThePrefilledConfirm() {
        val reduction = AccountReducer.reduce(
            loaded.copy(mode = AccountSheetMode.Closed),
            AccountEvent.Open(sourceId = "tieba", focus = AccountFocus.SignOut),
        )
        assertEquals(AccountSheetMode.List, reduction.state.mode)
        assertEquals("t1", reduction.state.pendingSignOut?.id)
    }

    @Test
    fun loginSuccessClosesTheSheetAndAsksForAFreshAccountRead() {
        val started = AccountReducer.reduce(
            loaded.copy(loginStrategy = testWebViewStrategy),
            AccountEvent.StartLogin,
        )
        assertEquals(AccountSheetMode.Login, started.state.mode)

        val submitted = AccountReducer.reduce(
            started.state,
            AccountEvent.SubmitLogin(mapOf("cookie" to "abc")),
        )
        assertTrue(submitted.state.submitting)
        val login = submitted.effects.single() as AccountEffect.Login
        assertEquals("tieba", login.sourceId)
        assertEquals(mapOf("cookie" to "abc"), login.inputs)

        val succeeded = AccountReducer.reduce(
            submitted.state,
            AccountEvent.LoginSucceeded(testAccount("t9", "tieba", "新账号", isCurrent = true)),
        )
        assertEquals(AccountSheetMode.Closed, succeeded.state.mode)
        assertFalse(succeeded.state.submitting)
        assertTrue(succeeded.effects.contains(AccountEffect.RefreshAccounts))
    }

    @Test
    fun loginFailureKeepsTheLoginSurfaceOpenWithTheError() {
        val started = AccountReducer.reduce(
            loaded.copy(loginStrategy = testManualStrategy),
            AccountEvent.StartLogin,
        )
        val submitted = AccountReducer.reduce(
            started.state,
            AccountEvent.SubmitLogin(emptyMap()),
        )
        val failed = AccountReducer.reduce(
            submitted.state,
            AccountEvent.LoginFailed("饼干无效"),
        )

        assertEquals(AccountSheetMode.Login, failed.state.mode)
        assertFalse(failed.state.submitting)
        assertEquals("饼干无效", failed.state.errorMessage)
    }

    @Test
    fun startLoginWithoutAResolvedStrategyStillOpensTheHostAndAsksForIt() {
        val reduction = AccountReducer.reduce(
            loaded.copy(loginStrategy = null),
            AccountEvent.StartLogin,
        )
        assertEquals(AccountSheetMode.Login, reduction.state.mode)
        assertEquals(AccountEffect.ResolveStrategy("tieba"), reduction.effects.single())
    }

    @Test
    fun startLoginOnASourceWithoutLoginCapabilityShowsAnError() {
        val state = loaded.copy(
            sources = loaded.sources.map {
                if (it.id == "tieba") it.copy(supportsLogin = false) else it
            },
        )
        val reduction = AccountReducer.reduce(state, AccountEvent.StartLogin)
        assertEquals(AccountSheetMode.List, reduction.state.mode)
        assertEquals("该来源暂不支持登录", reduction.state.errorMessage)
    }

    @Test
    fun repeatedSubmitWhileSubmittingDoesNothing() {
        val submitting = loaded.copy(
            mode = AccountSheetMode.Login,
            submitting = true,
            loginStrategy = testWebViewStrategy,
        )
        val reduction = AccountReducer.reduce(
            submitting,
            AccountEvent.SubmitLogin(emptyMap()),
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
            lastRemoved = RemovedAccount("tieba", 0, testAccount("t1", "tieba", "旧账号")),
        )
        val closed = AccountReducer.reduce(open, AccountEvent.Close)
        assertEquals(AccountSheetMode.Closed, closed.state.mode)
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
        val reduction = AccountReducer.reduce(
            optimistic,
            AccountEvent.AccountsLoaded(
                listOf(testAccount("t1", "tieba", "旧账号", isCurrent = true)),
            ),
        )
        assertEquals(listOf("t1"), reduction.state.accountsFor("tieba").map { it.id })
        assertNotNull(reduction.state.currentAccountFor("tieba"))
    }
}
