package ai.saniou.thread.feature.auth

import ai.saniou.coreui.components.theme.ThreadSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * First-run behaviour: the screen appears exactly once, both choices are persisted, and a login
 * choice asks the host to open the account overlay instead of collecting a credential here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthOnboardingTest {

    private val sources = listOf(
        AuthOnboardingSource("tieba", "贴吧", ThreadSource.Tieba, canLogin = true),
        AuthOnboardingSource("feed", "订阅", ThreadSource.Feed, canLogin = false),
    )

    private class RecordingDependencies(
        var completed: Boolean = false,
        var failWrite: Boolean = false,
        private val sources: List<AuthOnboardingSource> = emptyList(),
    ) : AuthOnboardingDependencies {
        var writes: Int = 0
            private set

        override fun sources(): List<AuthOnboardingSource> = sources

        override suspend fun isCompleted(): Boolean = completed

        override suspend fun markCompleted() {
            if (failWrite) throw IllegalStateException("设置存储不可用")
            writes += 1
            completed = true
        }
    }

    @Test
    fun aFreshInstallOpensOnTheWelcomePanel() = runTest {
        val store = AuthOnboardingStore(RecordingDependencies(sources = sources), this)

        store.start()
        advanceUntilIdle()

        assertTrue(store.state.value.visible)
        assertEquals(AuthOnboardingStep.Welcome, store.state.value.step)
        assertEquals(listOf("tieba"), store.state.value.loginSources.map { it.id })
    }

    @Test
    fun anExistingInstallNeverSeesTheScreen() = runTest {
        val store = AuthOnboardingStore(RecordingDependencies(completed = true, sources = sources), this)

        store.start()
        advanceUntilIdle()

        assertFalse(store.state.value.visible)
    }

    @Test
    fun theGuestChoiceIsPersistedAndClosesTheScreen() = runTest {
        val dependencies = RecordingDependencies(sources = sources)
        val store = AuthOnboardingStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEvent.ContinueAsGuest)
        advanceUntilIdle()

        assertEquals(1, dependencies.writes)
        assertTrue(dependencies.completed)
        assertFalse(store.state.value.visible)
        assertNull(store.state.value.pendingLoginSourceId)
    }

    @Test
    fun theLoginChoicePersistsAndHandsTheSourceToTheHost() = runTest {
        val dependencies = RecordingDependencies(sources = sources)
        val store = AuthOnboardingStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEvent.ContinueToSources)
        store.dispatch(AuthOnboardingEvent.LoginWith("tieba"))
        advanceUntilIdle()

        assertEquals(1, dependencies.writes)
        assertEquals("tieba", store.state.value.pendingLoginSourceId)
        // The overlay is gone before the account sheet opens, so it cannot reappear behind it.
        assertFalse(store.state.value.visible)

        store.dispatch(AuthOnboardingEvent.LoginHandled)
        assertNull(store.state.value.pendingLoginSourceId)
    }

    @Test
    fun aLoginForASourceWithoutLoginCapabilityIsRefused() = runTest {
        val dependencies = RecordingDependencies(sources = sources)
        val store = AuthOnboardingStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(AuthOnboardingEvent.ContinueToSources)

        store.dispatch(AuthOnboardingEvent.LoginWith("feed"))
        advanceUntilIdle()

        assertEquals(0, dependencies.writes)
        assertEquals("该来源暂不支持登录", store.state.value.error)
        assertNull(store.state.value.pendingLoginSourceId)
    }

    @Test
    fun aFailedWriteKeepsTheScreenOpenWithTheReason() = runTest {
        val dependencies = RecordingDependencies(sources = sources, failWrite = true)
        val store = AuthOnboardingStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEvent.ContinueAsGuest)
        advanceUntilIdle()

        assertTrue(store.state.value.visible, "a failed write must not look like a saved choice")
        assertEquals("设置存储不可用", store.state.value.error)
        assertFalse(store.state.value.submitting)
    }

    @Test
    fun anEmptyCatalogStillLetsTheReaderContinueAsGuest() = runTest {
        val store = AuthOnboardingStore(RecordingDependencies(), this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEvent.ContinueToSources)

        assertEquals(AuthOnboardingStep.Sources, store.state.value.step)
        assertTrue(store.state.value.error.orEmpty().contains("还没有可登录的来源"))
        assertTrue(store.state.value.loginSources.isEmpty())
    }

    @Test
    fun backReturnsToTheWelcomePanel() {
        val state = AuthOnboardingState(
            visible = true,
            step = AuthOnboardingStep.Sources,
            sources = sources,
            error = "x",
        )

        val reduction = AuthOnboardingReducer.reduce(state, AuthOnboardingEvent.Back)

        assertEquals(AuthOnboardingStep.Welcome, reduction.state.step)
        assertNull(reduction.state.error)
    }
}
