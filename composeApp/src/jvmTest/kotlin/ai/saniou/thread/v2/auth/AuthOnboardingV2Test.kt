package ai.saniou.thread.v2.auth

import ai.saniou.coreui.v2.theme.ThreadSourceV2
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
class AuthOnboardingV2Test {

    private val sources = listOf(
        AuthOnboardingSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canLogin = true),
        AuthOnboardingSourceV2("feed", "订阅", ThreadSourceV2.Feed, canLogin = false),
    )

    private class RecordingDependencies(
        var completed: Boolean = false,
        var failWrite: Boolean = false,
        private val sources: List<AuthOnboardingSourceV2> = emptyList(),
    ) : AuthOnboardingDependenciesV2 {
        var writes: Int = 0
            private set

        override fun sources(): List<AuthOnboardingSourceV2> = sources

        override suspend fun isCompleted(): Boolean = completed

        override suspend fun markCompleted() {
            if (failWrite) throw IllegalStateException("设置存储不可用")
            writes += 1
            completed = true
        }
    }

    @Test
    fun aFreshInstallOpensOnTheWelcomePanel() = runTest {
        val store = AuthOnboardingStoreV2(RecordingDependencies(sources = sources), this)

        store.start()
        advanceUntilIdle()

        assertTrue(store.state.value.visible)
        assertEquals(AuthOnboardingStepV2.Welcome, store.state.value.step)
        assertEquals(listOf("tieba"), store.state.value.loginSources.map { it.id })
    }

    @Test
    fun anExistingInstallNeverSeesTheScreen() = runTest {
        val store = AuthOnboardingStoreV2(RecordingDependencies(completed = true, sources = sources), this)

        store.start()
        advanceUntilIdle()

        assertFalse(store.state.value.visible)
    }

    @Test
    fun theGuestChoiceIsPersistedAndClosesTheScreen() = runTest {
        val dependencies = RecordingDependencies(sources = sources)
        val store = AuthOnboardingStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEventV2.ContinueAsGuest)
        advanceUntilIdle()

        assertEquals(1, dependencies.writes)
        assertTrue(dependencies.completed)
        assertFalse(store.state.value.visible)
        assertNull(store.state.value.pendingLoginSourceId)
    }

    @Test
    fun theLoginChoicePersistsAndHandsTheSourceToTheHost() = runTest {
        val dependencies = RecordingDependencies(sources = sources)
        val store = AuthOnboardingStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEventV2.ContinueToSources)
        store.dispatch(AuthOnboardingEventV2.LoginWith("tieba"))
        advanceUntilIdle()

        assertEquals(1, dependencies.writes)
        assertEquals("tieba", store.state.value.pendingLoginSourceId)
        // The overlay is gone before the account sheet opens, so it cannot reappear behind it.
        assertFalse(store.state.value.visible)

        store.dispatch(AuthOnboardingEventV2.LoginHandled)
        assertNull(store.state.value.pendingLoginSourceId)
    }

    @Test
    fun aLoginForASourceWithoutLoginCapabilityIsRefused() = runTest {
        val dependencies = RecordingDependencies(sources = sources)
        val store = AuthOnboardingStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(AuthOnboardingEventV2.ContinueToSources)

        store.dispatch(AuthOnboardingEventV2.LoginWith("feed"))
        advanceUntilIdle()

        assertEquals(0, dependencies.writes)
        assertEquals("该来源暂不支持登录", store.state.value.error)
        assertNull(store.state.value.pendingLoginSourceId)
    }

    @Test
    fun aFailedWriteKeepsTheScreenOpenWithTheReason() = runTest {
        val dependencies = RecordingDependencies(sources = sources, failWrite = true)
        val store = AuthOnboardingStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEventV2.ContinueAsGuest)
        advanceUntilIdle()

        assertTrue(store.state.value.visible, "a failed write must not look like a saved choice")
        assertEquals("设置存储不可用", store.state.value.error)
        assertFalse(store.state.value.submitting)
    }

    @Test
    fun anEmptyCatalogStillLetsTheReaderContinueAsGuest() = runTest {
        val store = AuthOnboardingStoreV2(RecordingDependencies(), this)
        store.start()
        advanceUntilIdle()

        store.dispatch(AuthOnboardingEventV2.ContinueToSources)

        assertEquals(AuthOnboardingStepV2.Sources, store.state.value.step)
        assertTrue(store.state.value.error.orEmpty().contains("还没有可登录的来源"))
        assertTrue(store.state.value.loginSources.isEmpty())
    }

    @Test
    fun backReturnsToTheWelcomePanel() {
        val state = AuthOnboardingStateV2(
            visible = true,
            step = AuthOnboardingStepV2.Sources,
            sources = sources,
            error = "x",
        )

        val reduction = AuthOnboardingReducerV2.reduce(state, AuthOnboardingEventV2.Back)

        assertEquals(AuthOnboardingStepV2.Welcome, reduction.state.step)
        assertNull(reduction.state.error)
    }
}
