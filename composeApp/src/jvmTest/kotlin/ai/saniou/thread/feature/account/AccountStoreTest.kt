package ai.saniou.thread.feature.account

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountStoreTest {

    private val accounts = listOf(
        testAccount("t1", "tieba", "旧账号", isCurrent = true),
        testAccount("n1", "nmb", "测试昵称", isCurrent = true),
        testAccount("n2", "nmb", "备用昵称"),
    )

    @Test
    fun startLoadsSourcesOnceAndObservesAccounts() = runTest {
        val dependencies = FakeAccountDependencies(accounts)
        val store = AccountStore(dependencies, this)

        store.start()
        store.start()
        advanceUntilIdle()

        assertEquals(1, dependencies.sourcesCalls)
        assertEquals(1, dependencies.accountSubscriptions)
        assertEquals("tieba", store.state.value.selectedSourceId)
        assertEquals(listOf("t1"), store.state.value.accountsFor("tieba").map { it.id })
        assertTrue(store.state.value.loaded)
        store.stop()
    }

    @Test
    fun openingTheSheetRefreshesSourcesAccountsAndStrategy() = runTest {
        val dependencies = FakeAccountDependencies(accounts)
        val store = AccountStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AccountEvent.Open(sourceId = "nmb"))
        advanceUntilIdle()

        assertEquals(2, dependencies.sourcesCalls)
        assertTrue(dependencies.accountSubscriptions >= 2)
        assertTrue(dependencies.strategyCalls.contains("nmb"))
        assertEquals(testManualStrategy, store.state.value.loginStrategy)
        assertEquals(AccountSheetMode.List, store.state.value.mode)
        store.stop()
    }

    @Test
    fun loginCallsThePortClosesTheSheetAndRefreshesAccounts() = runTest {
        val created = testAccount("n3", "nmb", "新账户", isCurrent = true)
        val dependencies = FakeAccountDependencies(
            accounts = accounts,
            loginResult = Result.success(created),
        )
        val store = AccountStore(dependencies, this)
        store.start()
        store.dispatch(AccountEvent.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEvent.StartLogin)
        store.dispatch(AccountEvent.SubmitLogin(mapOf("cookie" to "abc")))
        advanceUntilIdle()

        assertEquals(listOf("nmb" to mapOf("cookie" to "abc")), dependencies.loginCalls)
        assertEquals(AccountSheetMode.Closed, store.state.value.mode)
        assertFalse(store.state.value.submitting)
        assertNull(store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun loginFailureStaysOpenWithTheErrorAndDoesNotRefresh() = runTest {
        val dependencies = FakeAccountDependencies(
            accounts = accounts,
            loginResult = Result.failure(IllegalStateException("饼干无效")),
        )
        val store = AccountStore(dependencies, this)
        store.start()
        store.dispatch(AccountEvent.Open(sourceId = "nmb"))
        advanceUntilIdle()
        val subscriptions = dependencies.accountSubscriptions

        store.dispatch(AccountEvent.StartLogin)
        store.dispatch(AccountEvent.SubmitLogin(emptyMap()))
        advanceUntilIdle()

        assertEquals(AccountSheetMode.Login, store.state.value.mode)
        assertFalse(store.state.value.submitting)
        assertEquals("饼干无效", store.state.value.errorMessage)
        assertEquals(subscriptions, dependencies.accountSubscriptions)
        store.stop()
    }

    @Test
    fun failedSwitchRollsTheCurrentMarkerBack() = runTest {
        val dependencies = FakeAccountDependencies(
            accounts = accounts,
            switchResult = Result.failure(IllegalStateException("offline")),
        )
        val store = AccountStore(dependencies, this)
        store.start()
        store.dispatch(AccountEvent.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEvent.RequestSwitch("n2"))
        store.dispatch(AccountEvent.ConfirmSwitch)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "n2"), dependencies.switchCalls)
        assertEquals("n1", store.state.value.currentAccountFor("nmb")?.id)
        assertEquals("offline", store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun signOutDeletesTheCredentialAndKeepsTheSheetUsable() = runTest {
        val dependencies = FakeAccountDependencies(accounts)
        val store = AccountStore(dependencies, this)
        store.start()
        store.dispatch(AccountEvent.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEvent.RequestSignOut("n2"))
        store.dispatch(AccountEvent.ConfirmSignOut)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "n2"), dependencies.signOutCalls)
        assertTrue(store.state.value.accountsFor("nmb").none { it.id == "n2" })
        assertEquals(AccountSheetMode.List, store.state.value.mode)
        assertNull(store.state.value.lastRemoved)
        store.stop()
    }

    @Test
    fun aFailedSignOutRestoresTheAccountAndReportsTheError() = runTest {
        val dependencies = FakeAccountDependencies(
            accounts = accounts,
            signOutResult = Result.failure(IllegalStateException("database locked")),
        )
        val store = AccountStore(dependencies, this)
        store.start()
        store.dispatch(AccountEvent.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEvent.RequestSignOut("n2"))
        store.dispatch(AccountEvent.ConfirmSignOut)
        advanceUntilIdle()

        assertNotNull(store.state.value.accountsFor("nmb").firstOrNull { it.id == "n2" })
        assertEquals("database locked", store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun aRepositoryFlowFailureBecomesAnInlineError() = runTest {
        val dependencies = object : AccountDependencies by FakeAccountDependencies(accounts) {
            override fun observeAccounts() = flow<List<Account>> {
                throw IllegalStateException("db unavailable")
            }
        }
        val store = AccountStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        assertEquals("db unavailable", store.state.value.errorMessage)
        assertTrue(store.state.value.loaded)
        store.stop()
    }

    @Test
    fun importingASiteCookieCallsTheLoginPortAndClosesTheSheet() = runTest {
        val dependencies = FakeAccountDependencies(accounts).apply {
            siteCookiesResult = Result.success(
                listOf(SiteCookie(id = "9", name = "备用饼干", value = "hash-9")),
            )
        }
        val store = AccountStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AccountEvent.SelectSource("nmb"))
        store.dispatch(AccountEvent.StartSiteCookieImport)
        advanceUntilIdle()

        assertEquals(listOf("nmb"), dependencies.siteCookieCalls)
        assertEquals("备用饼干", store.state.value.siteCookies?.cookies?.single()?.name)

        store.dispatch(AccountEvent.ImportSiteCookie("9"))
        advanceUntilIdle()

        assertEquals("hash-9", dependencies.loginCalls.last().second["cookie"])
        assertNull(store.state.value.siteCookies)
        assertNotNull(store.state.value.notice)
        store.stop()
    }

    @Test
    fun aSiteCookieListFailureStaysInTheSheet() = runTest {
        val dependencies = FakeAccountDependencies(accounts).apply {
            siteCookiesResult = Result.failure(IllegalStateException("站点拒绝读取饼干"))
        }
        val store = AccountStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AccountEvent.SelectSource("nmb"))
        store.dispatch(AccountEvent.StartSiteCookieImport)
        advanceUntilIdle()

        assertEquals("站点拒绝读取饼干", store.state.value.siteCookies?.error)
        assertFalse(store.state.value.siteCookies?.loading == true)
        store.stop()
    }
}
