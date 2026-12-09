package ai.saniou.thread.feature.settings

import ai.saniou.thread.network.HttpProxyType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Timeouts, rate limits and proxy credentials are the values the engine reads per request.
 * A reducer bug here would persist a number that never reaches `NetworkPolicy`, which is
 * exactly the defect the audit reported for this family.
 */
class SettingsNetworkAdvancedReducerTest {

    private fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        SettingsReducer.reduce(state, event)

    private fun stateWith(network: NetworkState = loadedNetworkState()): SettingsState =
        loadedSettingsState().copy(network = network)

    @Test
    fun selectingATimeoutSavesItImmediately() {
        val reduction = reduce(stateWith(), SettingsEvent.ConnectTimeoutSelected(30_000))

        val effect = assertIs<SettingsEffect.SaveNetwork>(reduction.effects.single())
        assertEquals(30_000, effect.settings.timeoutConnectMillis)
        assertEquals(30_000, reduction.state.network.settings.timeoutConnectMillis)
    }

    @Test
    fun aPerSourceTimeoutIsStoredUnderItsSourceId() {
        val reduction = reduce(
            stateWith(),
            SettingsEvent.SourceTimeoutSelected("tieba", 120_000),
        )

        val effect = assertIs<SettingsEffect.SaveNetwork>(reduction.effects.single())
        assertEquals(120_000, effect.settings.sourceTimeoutMillis["tieba"])
    }

    @Test
    fun zeroMeansFollowTheGlobalBudget() {
        val saved = reduce(
            stateWith(loadedNetworkState(NetworkSettings(sourceTimeoutMillis = mapOf("nmb" to 90_000L)))),
            SettingsEvent.SourceTimeoutSelected("nmb", 0),
        )

        val effect = assertIs<SettingsEffect.SaveNetwork>(saved.effects.single())
        assertEquals(0L, effect.settings.sourceTimeoutMillis["nmb"])
    }

    @Test
    fun rateLimitSelectionsSaveConcurrencyAndWindow() {
        val concurrency = reduce(stateWith(), SettingsEvent.RateConcurrencySelected(1))
        assertEquals(
            1,
            assertIs<SettingsEffect.SaveNetwork>(concurrency.effects.single())
                .settings.rateConcurrency,
        )

        val window = reduce(stateWith(), SettingsEvent.RateWindowSelected(60))
        assertEquals(
            60,
            assertIs<SettingsEffect.SaveNetwork>(window.effects.single())
                .settings.rateWindowRequests,
        )
    }

    @Test
    fun proxyCredentialsAreDraftedAndCommittedWithTheProxy() {
        val enabled = reduce(
            stateWith(),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http),
        ).state
        val typedHost = reduce(enabled, SettingsEvent.ProxyHostChanged("proxy.test")).state
        val typedPort = reduce(typedHost, SettingsEvent.ProxyPortChanged("8080")).state
        val typedUser = reduce(typedPort, SettingsEvent.ProxyUsernameChanged("alice")).state
        val typedPassword = reduce(typedUser, SettingsEvent.ProxyPasswordChanged(" s3 cret ")).state

        assertTrue(typedPassword.network.proxyCredentialsDirty)
        val committed = reduce(typedPassword, SettingsEvent.ProxyCommitted)

        val effect = assertIs<SettingsEffect.SaveNetwork>(committed.effects.single())
        assertEquals("alice", effect.settings.proxyUsername)
        assertEquals(" s3 cret ", effect.settings.proxyPassword)
    }

    @Test
    fun theProxyTestUsesTheTypedValuesAndReportsTheRealResult() {
        val enabled = reduce(
            stateWith(),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Socks),
        ).state
        val typed = reduce(
            reduce(
                reduce(enabled, SettingsEvent.ProxyHostChanged("10.0.0.9")).state,
                SettingsEvent.ProxyPortChanged("1080"),
            ).state,
            SettingsEvent.ProxyUsernameChanged("bob"),
        ).state

        val requested = reduce(typed, SettingsEvent.ProxyTestRequested)
        val effect = assertIs<SettingsEffect.TestProxy>(requested.effects.single())
        assertEquals(HttpProxyType.Socks, effect.proxy.type)
        assertEquals("10.0.0.9", effect.proxy.host)
        assertEquals(1080, effect.proxy.port)
        assertEquals("bob", effect.proxy.username)
        assertEquals(ProxyTestPhase.Running, requested.state.network.proxyTestPhase)

        val succeeded = reduce(
            requested.state,
            SettingsEvent.ProxyTestSucceeded(
                effect.token,
                ProxyTestResult(true, 204, 18, "代理可用：204"),
            ),
        )
        val phase = assertIs<ProxyTestPhase.Success>(succeeded.state.network.proxyTestPhase)
        assertEquals(204, phase.result.statusCode)
    }

    @Test
    fun aStaleProxyTestResultIsDropped() {
        val running = reduce(
            reduce(
                reduce(
                    reduce(stateWith(), SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http)).state,
                    SettingsEvent.ProxyHostChanged("proxy.test"),
                ).state,
                SettingsEvent.ProxyPortChanged("3128"),
            ).state,
            SettingsEvent.ProxyTestRequested,
        ).state

        val stale = reduce(
            running,
            SettingsEvent.ProxyTestFailed(token = 999, message = "old failure"),
        )

        assertEquals(running.network.proxyTestPhase, stale.state.network.proxyTestPhase)
    }

    @Test
    fun testingAnIncompleteProxyFailsWithoutAnEffect() {
        val enabled = reduce(
            stateWith(),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http),
        ).state

        val tested = reduce(enabled, SettingsEvent.ProxyTestRequested)

        assertTrue(tested.effects.isEmpty())
        val phase = assertIs<ProxyTestPhase.Failure>(tested.state.network.proxyTestPhase)
        assertEquals("请输入代理主机", phase.message)
    }

    @Test
    fun editingTheProxyDropsAPendingTestResult() {
        val running = reduce(
            reduce(
                reduce(
                    reduce(stateWith(), SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http)).state,
                    SettingsEvent.ProxyHostChanged("proxy.test"),
                ).state,
                SettingsEvent.ProxyPortChanged("3128"),
            ).state,
            SettingsEvent.ProxyTestRequested,
        ).state

        val edited = reduce(running, SettingsEvent.ProxyHostChanged("other.test"))

        assertEquals(ProxyTestPhase.Idle, edited.state.network.proxyTestPhase)
    }

    @Test
    fun nothingIsSavedBeforeTheFirstLoad() {
        val unloaded = SettingsState()

        val reduction = reduce(unloaded, SettingsEvent.ConnectTimeoutSelected(30_000))

        assertTrue(reduction.effects.isEmpty())
        assertNull(reduction.state.network.feedback)
    }
}
