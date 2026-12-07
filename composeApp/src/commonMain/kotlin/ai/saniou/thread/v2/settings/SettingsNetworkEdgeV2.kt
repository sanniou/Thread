package ai.saniou.thread.v2.settings

import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.vpn.VpnGuardSnapshot

/**
 * `network.edgeSelect` + `network.vpnGuard` intents.
 *
 * Both switches are persisted settings, so they save optimistically through the same
 * `SaveNetwork` effect every other discrete network row uses. The three diagnostic intents
 * only read or clear real state: the selector's live cache and one adapter scan.
 */
sealed interface EdgeEventV2 : SettingsEventV2 {
    data class EdgeSelectionToggled(val enabled: Boolean) : EdgeEventV2
    data class VpnGuardToggled(val enabled: Boolean) : EdgeEventV2

    data object EdgeOrdersRequested : EdgeEventV2
    data class EdgeOrdersLoaded(val orders: List<EdgeOrderSnapshot>) : EdgeEventV2
    data object ClearEdgeOrdersRequested : EdgeEventV2

    data object VpnCheckRequested : EdgeEventV2
    data class VpnStatusChanged(val snapshot: VpnGuardSnapshot) : EdgeEventV2

    /** Result of an action whose effect is not visible in the lists (a clear, a failed scan). */
    data class EdgeNotice(val message: String?) : EdgeEventV2
}

/**
 * Reducer for [EdgeEventV2].
 *
 * A toggle is a normal network save: it goes through `SettingsNetworkReducerV2`'s revision
 * and rollback rules, so a failed write restores the previous switch. The diagnostics
 * branches never invent a measurement: the list changes only when the port answers with
 * snapshots the selector actually holds.
 */
internal object SettingsNetworkEdgeReducerV2 {

    fun reduce(state: SettingsStateV2, event: EdgeEventV2): SettingsReductionV2 = when (event) {
        // Both toggles reuse the network slice's save path, so the revision/rollback
        // contract is identical to every other discrete network row.
        is EdgeEventV2.EdgeSelectionToggled -> SettingsNetworkReducerV2.save(
            state,
            state.network.settings.copy(edgeSelectionEnabled = event.enabled),
        )
        is EdgeEventV2.VpnGuardToggled -> SettingsNetworkReducerV2.save(
            state,
            state.network.settings.copy(vpnGuardEnabled = event.enabled),
        )
        EdgeEventV2.EdgeOrdersRequested -> withDiagnostics(
            state,
            listOf(SettingsEffectV2.LoadEdgeOrders),
        ) { it.copy(edgeOrdersLoading = true, edgeNotice = null) }
        is EdgeEventV2.EdgeOrdersLoaded -> withDiagnostics(state) {
            it.copy(edgeOrders = event.orders, edgeOrdersLoading = false)
        }
        EdgeEventV2.ClearEdgeOrdersRequested -> withDiagnostics(
            state,
            listOf(SettingsEffectV2.ClearEdgeOrders),
        ) { it.copy(edgeOrdersLoading = true, edgeNotice = null) }
        EdgeEventV2.VpnCheckRequested -> withDiagnostics(
            state,
            listOf(SettingsEffectV2.RefreshVpnGuard),
        ) { it.copy(vpnChecking = true, edgeNotice = null) }
        is EdgeEventV2.VpnStatusChanged -> withDiagnostics(state) {
            it.copy(vpn = event.snapshot, vpnChecking = false)
        }
        is EdgeEventV2.EdgeNotice -> withDiagnostics(state) {
            it.copy(
                edgeNotice = event.message,
                edgeOrdersLoading = false,
                vpnChecking = false,
            )
        }
    }

    private fun withDiagnostics(
        state: SettingsStateV2,
        effects: List<SettingsEffectV2> = emptyList(),
        update: (NetworkDiagnosticsV2) -> NetworkDiagnosticsV2,
    ): SettingsReductionV2 {
        val next = update(state.diagnostics)
        return SettingsReductionV2(
            if (next == state.diagnostics) state else state.copy(diagnostics = next),
            effects,
        )
    }
}
