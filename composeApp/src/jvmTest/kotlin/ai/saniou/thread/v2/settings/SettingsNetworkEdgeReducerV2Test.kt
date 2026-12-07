package ai.saniou.thread.v2.settings

import ai.saniou.thread.network.edge.EdgeOrderEntry
import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.vpn.VpnGuardSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `network.edgeSelect` + `network.vpnGuard` reducer contract: both switches are ordinary
 * network saves (same revision/rollback path), and the diagnostics only ever adopt what the
 * port answered.
 */
class SettingsNetworkEdgeReducerV2Test {

    private fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        SettingsReducerV2.reduce(state, event)

    private fun stateWith(
        network: NetworkStateV2 = loadedNetworkState(),
        diagnostics: NetworkDiagnosticsV2 = NetworkDiagnosticsV2(),
    ): SettingsStateV2 = loadedSettingsState().copy(network = network, diagnostics = diagnostics)

    private val snapshot = VpnGuardSnapshot(
        guardEnabled = true,
        edgeSelectionEnabled = true,
        checkedAtMillis = 1_000,
        tunnels = emptyList(),
    )

    private val order = EdgeOrderSnapshot(
        host = "linux.do",
        entries = listOf(
            EdgeOrderEntry("10.0.0.2", 12),
            EdgeOrderEntry("10.0.0.1", 90),
        ),
        measuredAtMillis = 1_000,
        expiresAtMillis = 61_000,
    )

    @Test
    fun turningOnMeasuredOrderingSavesImmediately() {
        val reduction = reduce(stateWith(), EdgeEventV2.EdgeSelectionToggled(true))

        val effect = assertIs<SettingsEffectV2.SaveNetwork>(reduction.effects.single())
        assertTrue(effect.settings.edgeSelectionEnabled)
        assertTrue(reduction.state.network.settings.edgeSelectionEnabled)
        assertTrue(reduction.state.network.saving)
        assertEquals(1L, effect.revision)
    }

    @Test
    fun turningOnTheVpnGuardSavesIt() {
        val reduction = reduce(stateWith(), EdgeEventV2.VpnGuardToggled(true))

        assertTrue(
            assertIs<SettingsEffectV2.SaveNetwork>(reduction.effects.single())
                .settings.vpnGuardEnabled,
        )
        assertTrue(reduction.state.network.settings.vpnGuardEnabled)
    }

    @Test
    fun selectingTheCurrentValueAgainEmitsNothing() {
        val start = stateWith(
            loadedNetworkState(NetworkSettingsV2(edgeSelectionEnabled = true)),
        )

        assertEquals(start, reduce(start, EdgeEventV2.EdgeSelectionToggled(true)).state)
    }

    @Test
    fun nothingSavesBeforeThePersistedValuesWereRead() {
        val state = SettingsStateV2()

        assertTrue(reduce(state, EdgeEventV2.EdgeSelectionToggled(true)).effects.isEmpty())
        assertTrue(reduce(state, EdgeEventV2.VpnGuardToggled(true)).effects.isEmpty())
    }

    @Test
    fun requestingOrdersMarksBusyAndRunsThePort() {
        val reduction = reduce(stateWith(), EdgeEventV2.EdgeOrdersRequested)

        assertTrue(reduction.state.diagnostics.edgeOrdersLoading)
        assertEquals(
            listOf(SettingsEffectV2.LoadEdgeOrders),
            reduction.effects,
        )
    }

    @Test
    fun loadedOrdersReplaceTheList() {
        val requested = reduce(stateWith(), EdgeEventV2.EdgeOrdersRequested).state
        val loaded = reduce(
            requested,
            EdgeEventV2.EdgeOrdersLoaded(listOf(order)),
        ).state.diagnostics

        assertEquals(listOf(order), loaded.edgeOrders)
        assertFalse(loaded.edgeOrdersLoading)
    }

    @Test
    fun clearingOrdersEmptiesTheListAndSaysSo() {
        val start = stateWith(diagnostics = NetworkDiagnosticsV2(edgeOrders = listOf(order)))
        val requested = reduce(start, EdgeEventV2.ClearEdgeOrdersRequested)

        assertEquals(listOf(SettingsEffectV2.ClearEdgeOrders), requested.effects)
        assertTrue(requested.state.diagnostics.edgeOrdersLoading)

        val answered = reduce(requested.state, EdgeEventV2.EdgeOrdersLoaded(emptyList())).state
        val noticed = reduce(answered, EdgeEventV2.EdgeNotice("已清除")).state.diagnostics
        assertTrue(noticed.edgeOrders.isEmpty())
        assertEquals("已清除", noticed.edgeNotice)
    }

    @Test
    fun aVpnCheckRunsThePortAndAdoptsTheSnapshot() {
        val requested = reduce(stateWith(), EdgeEventV2.VpnCheckRequested)
        assertEquals(listOf(SettingsEffectV2.RefreshVpnGuard), requested.effects)
        assertTrue(requested.state.diagnostics.vpnChecking)

        val answered = reduce(
            requested.state,
            EdgeEventV2.VpnStatusChanged(snapshot),
        ).state.diagnostics

        assertEquals(snapshot, answered.vpn)
        assertFalse(answered.vpnChecking)
    }

    @Test
    fun anEdgeNoticeClearsBothBusyFlags() {
        val start = stateWith(
            diagnostics = NetworkDiagnosticsV2(
                edgeOrdersLoading = true,
                vpnChecking = true,
                edgeNotice = null,
            ),
        )
        val reduction = reduce(start, EdgeEventV2.EdgeNotice("失败"))

        assertEquals("失败", reduction.state.diagnostics.edgeNotice)
        assertFalse(reduction.state.diagnostics.edgeOrdersLoading)
        assertFalse(reduction.state.diagnostics.vpnChecking)
    }

    @Test
    fun theDiagnosticsSliceStartsEmptyAndHonest() {
        val diagnostics = NetworkDiagnosticsV2()

        assertTrue(diagnostics.edgeOrders.isEmpty())
        assertNull(diagnostics.vpn)
        assertNull(diagnostics.edgeNotice)
    }
}
