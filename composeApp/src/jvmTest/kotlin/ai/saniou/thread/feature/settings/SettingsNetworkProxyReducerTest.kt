package ai.saniou.thread.feature.settings

import ai.saniou.thread.network.doh.DohAttempt
import ai.saniou.thread.network.doh.DohHealthSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Proxy slice of Settings -> 网络: the type is a discrete control (saves now), host
 * and port are free-text (commit on demand), and a half-typed proxy never reaches the
 * engine policy.
 */
class SettingsNetworkProxyReducerTest {

    private fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        SettingsReducer.reduce(state, event)

    private fun stateWith(network: NetworkState = loadedNetworkState()): SettingsState =
        loadedSettingsState().copy(network = network)

    @Test
    fun enablingTheProxySavesTheTypeImmediately() {
        val reduction = reduce(stateWith(), SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http))

        val network = reduction.state.network
        assertEquals(NetworkProxyType.Http, network.settings.proxyType)
        assertTrue(network.saving)
        assertEquals(1, network.revision)
        val effect = assertIs<SettingsEffect.SaveNetwork>(reduction.effects.single())
        assertEquals(NetworkProxyType.Http, effect.settings.proxyType)
    }

    @Test
    fun hostAndPortOnlyChangeDrafts() {
        val typingHost = reduce(stateWith(), SettingsEvent.ProxyHostChanged("127.0.0.1"))
        assertTrue(typingHost.effects.isEmpty())
        assertEquals("127.0.0.1", typingHost.state.network.proxyHostDraft)

        val typingPort = reduce(typingHost.state, SettingsEvent.ProxyPortChanged("78a90"))
        assertTrue(typingPort.effects.isEmpty())
        // Non-digits never survive, so the field cannot produce "not a number".
        assertEquals("7890", typingPort.state.network.proxyPortDraft)
    }

    @Test
    fun commitPersistsHostAndPortTogether() {
        val enabled = reduce(
            stateWith(),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Socks),
        ).state
        val typed = reduce(
            reduce(enabled, SettingsEvent.ProxyHostChanged("10.0.0.2")).state,
            SettingsEvent.ProxyPortChanged("1080"),
        ).state

        assertTrue(typed.network.proxyDirty)
        val committed = reduce(typed, SettingsEvent.ProxyCommitted)

        val network = committed.state.network
        assertEquals("10.0.0.2", network.settings.proxyHost)
        assertEquals(1080, network.settings.proxyPort)
        assertFalse(network.proxyDirty)
        assertEquals(NetworkProxyType.Socks, network.settings.proxyType)
        assertIs<SettingsEffect.SaveNetwork>(committed.effects.single())
    }

    @Test
    fun aBlankHostIsReportedWithoutSaving() {
        val enabled = reduce(
            stateWith(),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http),
        ).state
        val committed = reduce(enabled, SettingsEvent.ProxyCommitted)

        assertTrue(committed.effects.isEmpty())
        val feedback = assertIs<SettingsFeedback.Failed>(committed.state.network.feedback)
        assertEquals("请输入代理主机", feedback.message)
    }

    @Test
    fun anOutOfRangePortIsReportedWithoutSaving() {
        val enabled = reduce(
            stateWith(),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http),
        ).state
        val typed = reduce(
            reduce(enabled, SettingsEvent.ProxyHostChanged("127.0.0.1")).state,
            SettingsEvent.ProxyPortChanged("0"),
        ).state

        val committed = reduce(typed, SettingsEvent.ProxyCommitted)

        assertTrue(committed.effects.isEmpty())
        assertEquals("端口需在 1–65535 之间", committed.state.network.proxyPortError)
    }

    @Test
    fun disablingTheProxyKeepsHostAndPortForLater() {
        val persisted = NetworkSettings(
            proxyType = NetworkProxyType.Http,
            proxyHost = "127.0.0.1",
            proxyPort = 7890,
        )
        val disabled = reduce(
            stateWith(loadedNetworkState(persisted)),
            SettingsEvent.ProxyTypeSelected(NetworkProxyType.Off),
        ).state

        assertEquals(NetworkProxyType.Off, disabled.network.settings.proxyType)
        assertEquals("127.0.0.1", disabled.network.settings.proxyHost)
        assertEquals(7890, disabled.network.settings.proxyPort)
        assertNull(disabled.network.settings.proxyError)
    }

    @Test
    fun nothingIsSavedBeforeTheFirstLoad() {
        val state = SettingsState().copy(network = NetworkState(loaded = false))

        val reduction = reduce(state, SettingsEvent.ProxyTypeSelected(NetworkProxyType.Http))

        assertTrue(reduction.effects.isEmpty())
        assertEquals(NetworkProxyType.Off, reduction.state.network.settings.proxyType)
    }

    @Test
    fun engineHealthIsDisplayedVerbatim() {
        val attempt = DohAttempt(
            providerName = "Cloudflare",
            hostname = "linux.do",
            success = true,
            latencyMillis = 42,
            atEpochMillis = 1_000,
        )
        val reduction = reduce(
            stateWith(),
            SettingsEvent.EngineHealthChanged(DohHealthSnapshot(last = attempt)),
        )

        assertEquals(attempt, reduction.state.network.engineHealth?.last)
        assertTrue(reduction.effects.isEmpty())
    }
}
