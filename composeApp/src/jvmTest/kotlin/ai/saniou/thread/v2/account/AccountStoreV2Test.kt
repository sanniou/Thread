package ai.saniou.thread.v2.account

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
class AccountStoreV2Test {

    private val accounts = listOf(
        testAccount("t1", "tieba", "旧账号", isCurrent = true),
        testAccount("n1", "nmb", "测试昵称", isCurrent = true),
        testAccount("n2", "nmb", "备用昵称"),
    )

    @Test
    fun startLoadsSourcesOnceAndObservesAccounts() = runTest {
        val dependencies = FakeAccountDependenciesV2(accounts)
        val store = AccountStoreV2(dependencies, this)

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
        val dependencies = FakeAccountDependenciesV2(accounts)
        val store = AccountStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        assertEquals(2, dependencies.sourcesCalls)
        assertTrue(dependencies.accountSubscriptions >= 2)
        assertTrue(dependencies.strategyCalls.contains("nmb"))
        assertEquals(testManualStrategy, store.state.value.loginStrategy)
        assertEquals(AccountSheetModeV2.List, store.state.value.mode)
        store.stop()
    }

    @Test
    fun loginCallsThePortClosesTheSheetAndRefreshesAccounts() = runTest {
        val created = testAccount("n3", "nmb", "新账户", isCurrent = true)
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            loginResult = Result.success(created),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.StartLogin)
        store.dispatch(AccountEventV2.SubmitLogin(mapOf("cookie" to "abc")))
        advanceUntilIdle()

        assertEquals(listOf("nmb" to mapOf("cookie" to "abc")), dependencies.loginCalls)
        assertEquals(AccountSheetModeV2.Closed, store.state.value.mode)
        assertFalse(store.state.value.submitting)
        assertNull(store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun loginFailureStaysOpenWithTheErrorAndDoesNotRefresh() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            loginResult = Result.failure(IllegalStateException("饼干无效")),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()
        val subscriptions = dependencies.accountSubscriptions

        store.dispatch(AccountEventV2.StartLogin)
        store.dispatch(AccountEventV2.SubmitLogin(emptyMap()))
        advanceUntilIdle()

        assertEquals(AccountSheetModeV2.Login, store.state.value.mode)
        assertFalse(store.state.value.submitting)
        assertEquals("饼干无效", store.state.value.errorMessage)
        assertEquals(subscriptions, dependencies.accountSubscriptions)
        store.stop()
    }

    @Test
    fun failedSwitchRollsTheCurrentMarkerBack() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            switchResult = Result.failure(IllegalStateException("offline")),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.RequestSwitch("n2"))
        store.dispatch(AccountEventV2.ConfirmSwitch)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "n2"), dependencies.switchCalls)
        assertEquals("n1", store.state.value.currentAccountFor("nmb")?.id)
        assertEquals("offline", store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun signOutDeletesTheCredentialAndKeepsTheSheetUsable() = runTest {
        val dependencies = FakeAccountDependenciesV2(accounts)
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.RequestSignOut("n2"))
        store.dispatch(AccountEventV2.ConfirmSignOut)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "n2"), dependencies.signOutCalls)
        assertTrue(store.state.value.accountsFor("nmb").none { it.id == "n2" })
        assertEquals(AccountSheetModeV2.List, store.state.value.mode)
        assertNull(store.state.value.lastRemoved)
        store.stop()
    }

    @Test
    fun aFailedSignOutRestoresTheAccountAndReportsTheError() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            signOutResult = Result.failure(IllegalStateException("database locked")),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.RequestSignOut("n2"))
        store.dispatch(AccountEventV2.ConfirmSignOut)
        advanceUntilIdle()

        assertNotNull(store.state.value.accountsFor("nmb").firstOrNull { it.id == "n2" })
        assertEquals("database locked", store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun aRepositoryFlowFailureBecomesAnInlineError() = runTest {
        val dependencies = object : AccountDependenciesV2 by FakeAccountDependenciesV2(accounts) {
            override fun observeAccounts() = flow<List<AccountV2>> {
                throw IllegalStateException("db unavailable")
            }
        }
        val store = AccountStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        assertEquals("db unavailable", store.state.value.errorMessage)
        assertTrue(store.state.value.loaded)
        store.stop()
    }
}
