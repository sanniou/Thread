package ai.saniou.thread.v2.settings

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
class SettingsNetworkAdvancedReducerV2Test {

    private fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        SettingsReducerV2.reduce(state, event)

    private fun stateWith(network: NetworkStateV2 = loadedNetworkState()): SettingsStateV2 =
        loadedSettingsState().copy(network = network)

    @Test
    fun selectingATimeoutSavesItImmediately() {
        val reduction = reduce(stateWith(), SettingsEventV2.ConnectTimeoutSelected(30_000))

        val effect = assertIs<SettingsEffectV2.SaveNetwork>(reduction.effects.single())
        assertEquals(30_000, effect.settings.timeoutConnectMillis)
        assertEquals(30_000, reduction.state.network.settings.timeoutConnectMillis)
    }

    @Test
    fun aPerSourceTimeoutIsStoredUnderItsSourceId() {
        val reduction = reduce(
            stateWith(),
            SettingsEventV2.SourceTimeoutSelected("tieba", 120_000),
        )

        val effect = assertIs<SettingsEffectV2.SaveNetwork>(reduction.effects.single())
        assertEquals(120_000, effect.settings.sourceTimeoutMillis["tieba"])
    }

    @Test
    fun zeroMeansFollowTheGlobalBudget() {
        val saved = reduce(
            stateWith(loadedNetworkState(NetworkSettingsV2(sourceTimeoutMillis = mapOf("nmb" to 90_000L)))),
            SettingsEventV2.SourceTimeoutSelected("nmb", 0),
        )

        val effect = assertIs<SettingsEffectV2.SaveNetwork>(saved.effects.single())
        assertEquals(0L, effect.settings.sourceTimeoutMillis["nmb"])
    }

    @Test
    fun rateLimitSelectionsSaveConcurrencyAndWindow() {
        val concurrency = reduce(stateWith(), SettingsEventV2.RateConcurrencySelected(1))
        assertEquals(
            1,
            assertIs<SettingsEffectV2.SaveNetwork>(concurrency.effects.single())
                .settings.rateConcurrency,
        )

        val window = reduce(stateWith(), SettingsEventV2.RateWindowSelected(60))
        assertEquals(
            60,
            assertIs<SettingsEffectV2.SaveNetwork>(window.effects.single())
                .settings.rateWindowRequests,
        )
    }

    @Test
    fun proxyCredentialsAreDraftedAndCommittedWithTheProxy() {
        val enabled = reduce(
            stateWith(),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http),
        ).state
        val typedHost = reduce(enabled, SettingsEventV2.ProxyHostChanged("proxy.test")).state
        val typedPort = reduce(typedHost, SettingsEventV2.ProxyPortChanged("8080")).state
        val typedUser = reduce(typedPort, SettingsEventV2.ProxyUsernameChanged("alice")).state
        val typedPassword = reduce(typedUser, SettingsEventV2.ProxyPasswordChanged(" s3 cret ")).state

        assertTrue(typedPassword.network.proxyCredentialsDirty)
        val committed = reduce(typedPassword, SettingsEventV2.ProxyCommitted)

        val effect = assertIs<SettingsEffectV2.SaveNetwork>(committed.effects.single())
        assertEquals("alice", effect.settings.proxyUsername)
        assertEquals(" s3 cret ", effect.settings.proxyPassword)
    }

    @Test
    fun theProxyTestUsesTheTypedValuesAndReportsTheRealResult() {
        val enabled = reduce(
            stateWith(),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Socks),
        ).state
        val typed = reduce(
            reduce(
                reduce(enabled, SettingsEventV2.ProxyHostChanged("10.0.0.9")).state,
                SettingsEventV2.ProxyPortChanged("1080"),
            ).state,
            SettingsEventV2.ProxyUsernameChanged("bob"),
        ).state

        val requested = reduce(typed, SettingsEventV2.ProxyTestRequested)
        val effect = assertIs<SettingsEffectV2.TestProxy>(requested.effects.single())
        assertEquals(HttpProxyType.Socks, effect.proxy.type)
        assertEquals("10.0.0.9", effect.proxy.host)
        assertEquals(1080, effect.proxy.port)
        assertEquals("bob", effect.proxy.username)
        assertEquals(ProxyTestPhaseV2.Running, requested.state.network.proxyTestPhase)

        val succeeded = reduce(
            requested.state,
            SettingsEventV2.ProxyTestSucceeded(
                effect.token,
                ProxyTestResultV2(true, 204, 18, "代理可用：204"),
            ),
        )
        val phase = assertIs<ProxyTestPhaseV2.Success>(succeeded.state.network.proxyTestPhase)
        assertEquals(204, phase.result.statusCode)
    }

    @Test
    fun aStaleProxyTestResultIsDropped() {
        val running = reduce(
            reduce(
                reduce(
                    reduce(stateWith(), SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http)).state,
                    SettingsEventV2.ProxyHostChanged("proxy.test"),
                ).state,
                SettingsEventV2.ProxyPortChanged("3128"),
            ).state,
            SettingsEventV2.ProxyTestRequested,
        ).state

        val stale = reduce(
            running,
            SettingsEventV2.ProxyTestFailed(token = 999, message = "old failure"),
        )

        assertEquals(running.network.proxyTestPhase, stale.state.network.proxyTestPhase)
    }

    @Test
    fun testingAnIncompleteProxyFailsWithoutAnEffect() {
        val enabled = reduce(
            stateWith(),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http),
        ).state

        val tested = reduce(enabled, SettingsEventV2.ProxyTestRequested)

        assertTrue(tested.effects.isEmpty())
        val phase = assertIs<ProxyTestPhaseV2.Failure>(tested.state.network.proxyTestPhase)
        assertEquals("请输入代理主机", phase.message)
    }

    @Test
    fun editingTheProxyDropsAPendingTestResult() {
        val running = reduce(
            reduce(
                reduce(
                    reduce(stateWith(), SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http)).state,
                    SettingsEventV2.ProxyHostChanged("proxy.test"),
                ).state,
                SettingsEventV2.ProxyPortChanged("3128"),
            ).state,
            SettingsEventV2.ProxyTestRequested,
        ).state

        val edited = reduce(running, SettingsEventV2.ProxyHostChanged("other.test"))

        assertEquals(ProxyTestPhaseV2.Idle, edited.state.network.proxyTestPhase)
    }

    @Test
    fun nothingIsSavedBeforeTheFirstLoad() {
        val unloaded = SettingsStateV2()

        val reduction = reduce(unloaded, SettingsEventV2.ConnectTimeoutSelected(30_000))

        assertTrue(reduction.effects.isEmpty())
        assertNull(reduction.state.network.feedback)
    }
}
