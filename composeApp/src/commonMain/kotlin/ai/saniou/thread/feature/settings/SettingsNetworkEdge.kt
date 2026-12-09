package ai.saniou.thread.feature.settings

import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.vpn.VpnGuardSnapshot

/**
 * `network.edgeSelect` + `network.vpnGuard` intents.
 *
 * Both switches are persisted settings, so they save optimistically through the same
 * `SaveNetwork` effect every other discrete network row uses. The three diagnostic intents
 * only read or clear real state: the selector's live cache and one adapter scan.
 */
sealed interface EdgeEvent : SettingsEvent {
    data class EdgeSelectionToggled(val enabled: Boolean) : EdgeEvent
    data class VpnGuardToggled(val enabled: Boolean) : EdgeEvent

    data object EdgeOrdersRequested : EdgeEvent
    data class EdgeOrdersLoaded(val orders: List<EdgeOrderSnapshot>) : EdgeEvent
    data object ClearEdgeOrdersRequested : EdgeEvent

    data object VpnCheckRequested : EdgeEvent
    data class VpnStatusChanged(val snapshot: VpnGuardSnapshot) : EdgeEvent

    /** Result of an action whose effect is not visible in the lists (a clear, a failed scan). */
    data class EdgeNotice(val message: String?) : EdgeEvent
}

/**
 * Reducer for [EdgeEvent].
 *
 * A toggle is a normal network save: it goes through `SettingsNetworkReducer`'s revision
 * and rollback rules, so a failed write restores the previous switch. The diagnostics
 * branches never invent a measurement: the list changes only when the port answers with
 * snapshots the selector actually holds.
 */
internal object SettingsNetworkEdgeReducer {

    fun reduce(state: SettingsState, event: EdgeEvent): SettingsReduction = when (event) {
        // Both toggles reuse the network slice's save path, so the revision/rollback
        // contract is identical to every other discrete network row.
        is EdgeEvent.EdgeSelectionToggled -> SettingsNetworkReducer.save(
            state,
            state.network.settings.copy(edgeSelectionEnabled = event.enabled),
        )
        is EdgeEvent.VpnGuardToggled -> SettingsNetworkReducer.save(
            state,
            state.network.settings.copy(vpnGuardEnabled = event.enabled),
        )
        EdgeEvent.EdgeOrdersRequested -> withDiagnostics(
            state,
            listOf(SettingsEffect.LoadEdgeOrders),
        ) { it.copy(edgeOrdersLoading = true, edgeNotice = null) }
        is EdgeEvent.EdgeOrdersLoaded -> withDiagnostics(state) {
            it.copy(edgeOrders = event.orders, edgeOrdersLoading = false)
        }
        EdgeEvent.ClearEdgeOrdersRequested -> withDiagnostics(
            state,
            listOf(SettingsEffect.ClearEdgeOrders),
        ) { it.copy(edgeOrdersLoading = true, edgeNotice = null) }
        EdgeEvent.VpnCheckRequested -> withDiagnostics(
            state,
            listOf(SettingsEffect.RefreshVpnGuard),
        ) { it.copy(vpnChecking = true, edgeNotice = null) }
        is EdgeEvent.VpnStatusChanged -> withDiagnostics(state) {
            it.copy(vpn = event.snapshot, vpnChecking = false)
        }
        is EdgeEvent.EdgeNotice -> withDiagnostics(state) {
            it.copy(
                edgeNotice = event.message,
                edgeOrdersLoading = false,
                vpnChecking = false,
            )
        }
    }

    private fun withDiagnostics(
        state: SettingsState,
        effects: List<SettingsEffect> = emptyList(),
        update: (NetworkDiagnostics) -> NetworkDiagnostics,
    ): SettingsReduction {
        val next = update(state.diagnostics)
        return SettingsReduction(
            if (next == state.diagnostics) state else state.copy(diagnostics = next),
            effects,
        )
    }
}
