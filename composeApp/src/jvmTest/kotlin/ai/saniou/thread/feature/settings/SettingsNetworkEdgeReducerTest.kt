package ai.saniou.thread.feature.settings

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
class SettingsNetworkEdgeReducerTest {

    private fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        SettingsReducer.reduce(state, event)

    private fun stateWith(
        network: NetworkState = loadedNetworkState(),
        diagnostics: NetworkDiagnostics = NetworkDiagnostics(),
    ): SettingsState = loadedSettingsState().copy(network = network, diagnostics = diagnostics)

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
        val reduction = reduce(stateWith(), EdgeEvent.EdgeSelectionToggled(true))

        val effect = assertIs<SettingsEffect.SaveNetwork>(reduction.effects.single())
        assertTrue(effect.settings.edgeSelectionEnabled)
        assertTrue(reduction.state.network.settings.edgeSelectionEnabled)
        assertTrue(reduction.state.network.saving)
        assertEquals(1L, effect.revision)
    }

    @Test
    fun turningOnTheVpnGuardSavesIt() {
        val reduction = reduce(stateWith(), EdgeEvent.VpnGuardToggled(true))

        assertTrue(
            assertIs<SettingsEffect.SaveNetwork>(reduction.effects.single())
                .settings.vpnGuardEnabled,
        )
        assertTrue(reduction.state.network.settings.vpnGuardEnabled)
    }

    @Test
    fun selectingTheCurrentValueAgainEmitsNothing() {
        val start = stateWith(
            loadedNetworkState(NetworkSettings(edgeSelectionEnabled = true)),
        )

        assertEquals(start, reduce(start, EdgeEvent.EdgeSelectionToggled(true)).state)
    }

    @Test
    fun nothingSavesBeforeThePersistedValuesWereRead() {
        val state = SettingsState()

        assertTrue(reduce(state, EdgeEvent.EdgeSelectionToggled(true)).effects.isEmpty())
        assertTrue(reduce(state, EdgeEvent.VpnGuardToggled(true)).effects.isEmpty())
    }

    @Test
    fun requestingOrdersMarksBusyAndRunsThePort() {
        val reduction = reduce(stateWith(), EdgeEvent.EdgeOrdersRequested)

        assertTrue(reduction.state.diagnostics.edgeOrdersLoading)
        assertEquals(
            listOf(SettingsEffect.LoadEdgeOrders),
            reduction.effects,
        )
    }

    @Test
    fun loadedOrdersReplaceTheList() {
        val requested = reduce(stateWith(), EdgeEvent.EdgeOrdersRequested).state
        val loaded = reduce(
            requested,
            EdgeEvent.EdgeOrdersLoaded(listOf(order)),
        ).state.diagnostics

        assertEquals(listOf(order), loaded.edgeOrders)
        assertFalse(loaded.edgeOrdersLoading)
    }

    @Test
    fun clearingOrdersEmptiesTheListAndSaysSo() {
        val start = stateWith(diagnostics = NetworkDiagnostics(edgeOrders = listOf(order)))
        val requested = reduce(start, EdgeEvent.ClearEdgeOrdersRequested)

        assertEquals(listOf(SettingsEffect.ClearEdgeOrders), requested.effects)
        assertTrue(requested.state.diagnostics.edgeOrdersLoading)

        val answered = reduce(requested.state, EdgeEvent.EdgeOrdersLoaded(emptyList())).state
        val noticed = reduce(answered, EdgeEvent.EdgeNotice("已清除")).state.diagnostics
        assertTrue(noticed.edgeOrders.isEmpty())
        assertEquals("已清除", noticed.edgeNotice)
    }

    @Test
    fun aVpnCheckRunsThePortAndAdoptsTheSnapshot() {
        val requested = reduce(stateWith(), EdgeEvent.VpnCheckRequested)
        assertEquals(listOf(SettingsEffect.RefreshVpnGuard), requested.effects)
        assertTrue(requested.state.diagnostics.vpnChecking)

        val answered = reduce(
            requested.state,
            EdgeEvent.VpnStatusChanged(snapshot),
        ).state.diagnostics

        assertEquals(snapshot, answered.vpn)
        assertFalse(answered.vpnChecking)
    }

    @Test
    fun anEdgeNoticeClearsBothBusyFlags() {
        val start = stateWith(
            diagnostics = NetworkDiagnostics(
                edgeOrdersLoading = true,
                vpnChecking = true,
                edgeNotice = null,
            ),
        )
        val reduction = reduce(start, EdgeEvent.EdgeNotice("失败"))

        assertEquals("失败", reduction.state.diagnostics.edgeNotice)
        assertFalse(reduction.state.diagnostics.edgeOrdersLoading)
        assertFalse(reduction.state.diagnostics.vpnChecking)
    }

    @Test
    fun theDiagnosticsSliceStartsEmptyAndHonest() {
        val diagnostics = NetworkDiagnostics()

        assertTrue(diagnostics.edgeOrders.isEmpty())
        assertNull(diagnostics.vpn)
        assertNull(diagnostics.edgeNotice)
    }
}
