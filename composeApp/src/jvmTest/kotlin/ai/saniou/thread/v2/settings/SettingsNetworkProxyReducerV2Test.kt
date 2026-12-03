package ai.saniou.thread.v2.settings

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
class SettingsNetworkProxyReducerV2Test {

    private fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        SettingsReducerV2.reduce(state, event)

    private fun stateWith(network: NetworkStateV2 = loadedNetworkState()): SettingsStateV2 =
        loadedSettingsState().copy(network = network)

    @Test
    fun enablingTheProxySavesTheTypeImmediately() {
        val reduction = reduce(stateWith(), SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http))

        val network = reduction.state.network
        assertEquals(NetworkProxyTypeV2.Http, network.settings.proxyType)
        assertTrue(network.saving)
        assertEquals(1, network.revision)
        val effect = assertIs<SettingsEffectV2.SaveNetwork>(reduction.effects.single())
        assertEquals(NetworkProxyTypeV2.Http, effect.settings.proxyType)
    }

    @Test
    fun hostAndPortOnlyChangeDrafts() {
        val typingHost = reduce(stateWith(), SettingsEventV2.ProxyHostChanged("127.0.0.1"))
        assertTrue(typingHost.effects.isEmpty())
        assertEquals("127.0.0.1", typingHost.state.network.proxyHostDraft)

        val typingPort = reduce(typingHost.state, SettingsEventV2.ProxyPortChanged("78a90"))
        assertTrue(typingPort.effects.isEmpty())
        // Non-digits never survive, so the field cannot produce "not a number".
        assertEquals("7890", typingPort.state.network.proxyPortDraft)
    }

    @Test
    fun commitPersistsHostAndPortTogether() {
        val enabled = reduce(
            stateWith(),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Socks),
        ).state
        val typed = reduce(
            reduce(enabled, SettingsEventV2.ProxyHostChanged("10.0.0.2")).state,
            SettingsEventV2.ProxyPortChanged("1080"),
        ).state

        assertTrue(typed.network.proxyDirty)
        val committed = reduce(typed, SettingsEventV2.ProxyCommitted)

        val network = committed.state.network
        assertEquals("10.0.0.2", network.settings.proxyHost)
        assertEquals(1080, network.settings.proxyPort)
        assertFalse(network.proxyDirty)
        assertEquals(NetworkProxyTypeV2.Socks, network.settings.proxyType)
        assertIs<SettingsEffectV2.SaveNetwork>(committed.effects.single())
    }

    @Test
    fun aBlankHostIsReportedWithoutSaving() {
        val enabled = reduce(
            stateWith(),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http),
        ).state
        val committed = reduce(enabled, SettingsEventV2.ProxyCommitted)

        assertTrue(committed.effects.isEmpty())
        val feedback = assertIs<SettingsFeedbackV2.Failed>(committed.state.network.feedback)
        assertEquals("请输入代理主机", feedback.message)
    }

    @Test
    fun anOutOfRangePortIsReportedWithoutSaving() {
        val enabled = reduce(
            stateWith(),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http),
        ).state
        val typed = reduce(
            reduce(enabled, SettingsEventV2.ProxyHostChanged("127.0.0.1")).state,
            SettingsEventV2.ProxyPortChanged("0"),
        ).state

        val committed = reduce(typed, SettingsEventV2.ProxyCommitted)

        assertTrue(committed.effects.isEmpty())
        assertEquals("端口需在 1–65535 之间", committed.state.network.proxyPortError)
    }

    @Test
    fun disablingTheProxyKeepsHostAndPortForLater() {
        val persisted = NetworkSettingsV2(
            proxyType = NetworkProxyTypeV2.Http,
            proxyHost = "127.0.0.1",
            proxyPort = 7890,
        )
        val disabled = reduce(
            stateWith(loadedNetworkState(persisted)),
            SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Off),
        ).state

        assertEquals(NetworkProxyTypeV2.Off, disabled.network.settings.proxyType)
        assertEquals("127.0.0.1", disabled.network.settings.proxyHost)
        assertEquals(7890, disabled.network.settings.proxyPort)
        assertNull(disabled.network.settings.proxyError)
    }

    @Test
    fun nothingIsSavedBeforeTheFirstLoad() {
        val state = SettingsStateV2().copy(network = NetworkStateV2(loaded = false))

        val reduction = reduce(state, SettingsEventV2.ProxyTypeSelected(NetworkProxyTypeV2.Http))

        assertTrue(reduction.effects.isEmpty())
        assertEquals(NetworkProxyTypeV2.Off, reduction.state.network.settings.proxyType)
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
            SettingsEventV2.EngineHealthChanged(DohHealthSnapshot(last = attempt)),
        )

        assertEquals(attempt, reduction.state.network.engineHealth?.last)
        assertTrue(reduction.effects.isEmpty())
    }
}
