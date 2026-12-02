package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.user.LoginSourceUseCase
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Adapter tests for [UserViewModel]: source selection, account observation and login strategy
 * resolution happen in the holder; the adapter only builds the dependencies.
 */
class UserViewModelTest {

    @Test
    fun startsLoadingWithNoSourceSelected() = runForumViewModelTest {
        val viewModel = UserViewModelHarness().createViewModel()

        assertEquals(UserUiState(), viewModel.state.value)
        assertEquals(true, viewModel.state.value.isLoading)
    }

    @Test
    fun loadDataIsForwardedAndResolvesTheLoginStrategy() = runForumViewModelTest {
        val harness = UserViewModelHarness()
        val viewModel = harness.createViewModel()

        viewModel.onEvent(UserContract.Event.LoadData(USER_SOURCE_ID))
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(USER_SOURCE_ID, state.sourceId)
        assertEquals(listOf("account-1"), state.cookies.map { it.id })
        assertNotNull(state.loginStrategy)
        assertFalse(state.isLoading)
        assertNull(state.errorDetail)
    }

    @Test
    fun sourcesWithoutLoginExposeNoStrategy() = runForumViewModelTest {
        val harness = UserViewModelHarness(sourceSupportsLogin = false)
        val viewModel = harness.createViewModel()

        viewModel.onEvent(UserContract.Event.LoadData(USER_SOURCE_ID))
        advanceUntilIdle()

        assertNull(viewModel.state.value.loginStrategy)
        assertEquals(listOf("account-1"), viewModel.state.value.cookies.map { it.id })
    }
}

private class UserViewModelHarness(
    sourceSupportsLogin: Boolean = true,
) {
    private val sourceRepository = FakeUserSourceRepository(userTestSource(supportsLogin = sourceSupportsLogin))
    private val accounts = FakeAccountRepository(
        accounts = mapOf(USER_SOURCE_ID to flowOf(listOf(testAccount("account-1")))),
    )

    fun createViewModel(): UserViewModel = UserViewModel(
        getAvailableSourcesUseCase = GetAvailableSourcesUseCase(sourceRepository),
        accountRepository = accounts,
        loginSourceUseCase = LoginSourceUseCase(FakeLoginRepository()),
    )
}
