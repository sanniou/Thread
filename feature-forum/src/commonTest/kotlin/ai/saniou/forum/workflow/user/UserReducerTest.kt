package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.user.LoginStrategy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserReducerTest {

    private fun reduce(state: UserUiState, action: UserAction) = UserReducer.reduce(state, action)

    @Test
    fun loadStartedResetsErrorStrategyAndLoading() {
        val state = reduce(
            UserUiState(
                isLoading = false,
                errorDetail = "boom",
                sourceId = "old",
                loginStrategy = LoginStrategy.Api(title = "old"),
            ),
            UserAction.LoadStarted("tieba"),
        )

        assertTrue(state.isLoading)
        assertNull(state.errorDetail)
        assertNull(state.loginStrategy)
        assertEquals("tieba", state.sourceId)
    }

    @Test
    fun loginStrategyLoadedStoresStrategy() {
        val strategy = LoginStrategy.Api(title = "web")

        val state = reduce(UserUiState(), UserAction.LoginStrategyLoaded(strategy))

        assertEquals(strategy, state.loginStrategy)
    }

    @Test
    fun accountsLoadedStopsLoadingAndSortsByPersistedOrder() {
        val state = reduce(
            UserUiState(isLoading = true),
            UserAction.AccountsLoaded(
                listOf(
                    testAccount("c", sort = 2),
                    testAccount("a", sort = 0),
                    testAccount("b", sort = 1),
                ),
            ),
        )

        assertFalse(state.isLoading)
        assertEquals(listOf("a", "b", "c"), state.cookies.map { it.id })
    }

    @Test
    fun loadFailedStopsLoadingAndKeepsDetail() {
        val state = reduce(
            UserUiState(isLoading = true),
            UserAction.LoadFailed("network down"),
        )

        assertFalse(state.isLoading)
        assertEquals("network down", state.errorDetail)
    }

    @Test
    fun accountOrderChangedReplacesCookiesUnsorted() {
        val reordered = listOf(testAccount("b", sort = 0), testAccount("a", sort = 1))

        val state = reduce(
            UserUiState(cookies = listOf(testAccount("a"), testAccount("b"))),
            UserAction.AccountOrderChanged(reordered),
        )

        assertEquals(listOf("b", "a"), state.cookies.map { it.id })
    }
}
