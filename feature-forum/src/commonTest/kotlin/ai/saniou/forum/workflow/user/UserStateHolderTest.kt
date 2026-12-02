package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserContract.Event
import ai.saniou.thread.domain.model.user.LoginStrategy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserStateHolderTest {

    @Test
    fun loadDataExposesLoginStrategyAndSortedAccounts() = runTest {
        val accounts = FakeAccountRepository(
            accounts = mapOf(
                USER_SOURCE_ID to flowOf(
                    listOf(testAccount("b", sort = 1), testAccount("a", sort = 0)),
                ),
            ),
        )
        val holder = UserStateHolder(
            userDependencies(
                source = userTestSource(loginStrategy = LoginStrategy.Api(title = "web")),
                accountRepository = accounts,
            ),
            backgroundScope,
        )

        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()

        val state = holder.state.value
        assertEquals(USER_SOURCE_ID, state.sourceId)
        assertEquals(LoginStrategy.Api(title = "web"), state.loginStrategy)
        assertEquals(listOf("a", "b"), state.cookies.map { it.id })
        assertFalse(state.isLoading)
        assertNull(state.errorDetail)
    }

    @Test
    fun unsupportedLoginSourceHasNoStrategy() = runTest {
        val holder = UserStateHolder(
            userDependencies(source = userTestSource(supportsLogin = false)),
            backgroundScope,
        )

        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()

        assertNull(holder.state.value.loginStrategy)
    }

    @Test
    fun loadFailureShowsDetailAndStopsLoading() = runTest {
        val accounts = FakeAccountRepository().apply {
            accountsFailure = IllegalStateException("db locked")
        }
        val holder = UserStateHolder(
            userDependencies(accountRepository = accounts),
            backgroundScope,
        )

        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()

        val state = holder.state.value
        assertFalse(state.isLoading)
        assertEquals("db locked", state.errorDetail)
    }

    @Test
    fun retryingAfterFailureClearsTheErrorAndLoadsAccounts() = runTest {
        val accounts = FakeAccountRepository(
            accounts = mapOf(USER_SOURCE_ID to flowOf(listOf(testAccount("a")))),
        ).apply {
            accountsFailure = IllegalStateException("offline")
        }
        val holder = UserStateHolder(
            userDependencies(accountRepository = accounts),
            backgroundScope,
        )

        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()
        assertEquals("offline", holder.state.value.errorDetail)

        accounts.accountsFailure = null
        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()

        val state = holder.state.value
        assertNull(state.errorDetail)
        assertFalse(state.isLoading)
        assertEquals(listOf("a"), state.cookies.map { it.id })
    }

    @Test
    fun switchingSourceCancelsPreviousObservation() = runTest {
        val accounts = mapOf(
            "first" to flow {
                emit(listOf(testAccount("stale")))
                kotlinx.coroutines.delay(100)
                emit(listOf(testAccount("stale-2")))
            },
            "second" to flowOf(listOf(testAccount("fresh"))),
        )
        val holder = UserStateHolder(
            userDependencies(
                accountRepository = FakeAccountRepository(accounts = accounts),
            ),
            backgroundScope,
        )

        holder.onEvent(Event.LoadData("first"))
        runCurrent()
        assertEquals(listOf("stale"), holder.state.value.cookies.map { it.id })

        holder.onEvent(Event.LoadData("second"))
        runCurrent()
        assertEquals(listOf("fresh"), holder.state.value.cookies.map { it.id })

        advanceTimeBy(200)
        runCurrent()
        assertEquals(listOf("fresh"), holder.state.value.cookies.map { it.id })
        assertEquals("second", holder.state.value.sourceId)
    }

    @Test
    fun addAccountFailureEmitsMessage() = runTest {
        val login = FakeLoginRepository().apply { failure = IllegalStateException("bad cookie") }
        val holder = UserStateHolder(
            userDependencies(loginRepository = login),
            backgroundScope,
        )
        val effects = backgroundScope.collectUserEffects(holder)
        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()

        holder.onEvent(Event.AddAccount(mapOf("cookie" to "x")))
        runCurrent()

        assertEquals(
            listOf<UserEffect>(
                UserEffect.ShowMessage(UserMessage.AddAccountFailed("bad cookie")),
            ),
            effects,
        )
    }

    @Test
    fun addAccountSuccessPassesInputsToLogin() = runTest {
        val login = FakeLoginRepository()
        val holder = UserStateHolder(
            userDependencies(loginRepository = login),
            backgroundScope,
        )
        holder.onEvent(Event.LoadData(USER_SOURCE_ID))
        runCurrent()

        holder.onEvent(Event.AddAccount(mapOf("cookie" to "x")))
        runCurrent()

        assertEquals(listOf(USER_SOURCE_ID to mapOf("cookie" to "x")), login.calls)
    }

    @Test
    fun deleteAccountFailureEmitsMessage() = runTest {
        val accounts = FakeAccountRepository().apply {
            deleteFailure = IllegalStateException("not found")
        }
        val holder = UserStateHolder(
            userDependencies(accountRepository = accounts),
            backgroundScope,
        )
        val effects = backgroundScope.collectUserEffects(holder)

        holder.onEvent(Event.DeleteAccount(testAccount("a")))
        runCurrent()

        assertEquals(
            listOf<UserEffect>(
                UserEffect.ShowMessage(UserMessage.DeleteAccountFailed("not found")),
            ),
            effects,
        )
    }

    @Test
    fun reorderUpdatesStateImmediatelyAndPersistsSortIndexes() = runTest {
        val accounts = FakeAccountRepository()
        val holder = UserStateHolder(
            userDependencies(accountRepository = accounts),
            backgroundScope,
        )

        holder.onEvent(
            Event.UpdateAccountOrder(listOf(testAccount("b", sort = 9), testAccount("a", sort = 9))),
        )

        // Local state is optimistic: the UI sees the new order before persistence runs.
        assertEquals(listOf("b", "a"), holder.state.value.cookies.map { it.id })

        runCurrent()
        assertEquals(listOf("b" to 0L, "a" to 1L), accounts.updated.map { it.id to it.sort })
    }
}
