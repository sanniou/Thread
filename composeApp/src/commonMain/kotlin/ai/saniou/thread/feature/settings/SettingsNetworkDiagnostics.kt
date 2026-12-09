package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.network.NetworkRequestLogEntry
import ai.saniou.thread.network.doh.DohCacheEntry
import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.vpn.VpnGuardSnapshot
import androidx.compose.runtime.Immutable

/**
 * Diagnostics slice of Settings → 网络.
 *
 * Everything here is a snapshot of something real: the bounded request log the transport
 * plugin writes, the resolver's live cache, and the `OperationsSnapshot` the source health is
 * already computed from. [notice] carries the result of an action whose effect is not visible
 * in the data (a copy, a clear) instead of pretending the list changed.
 */
@Immutable
data class NetworkDiagnostics(
    val log: List<NetworkRequestLogEntry> = emptyList(),
    val cache: List<DohCacheEntry> = emptyList(),
    val cacheLoading: Boolean = false,
    val operations: OperationsSnapshot = OperationsSnapshot(),
    val busySourceId: String? = null,
    val notice: String? = null,
    /** Measured orders the engine holds (`network.edgeSelect`); empty when none/unsupported. */
    val edgeOrders: List<EdgeOrderSnapshot> = emptyList(),
    val edgeOrdersLoading: Boolean = false,
    /** Last adapter scan (`network.vpnGuard`); `null` until the first scan answers. */
    val vpn: VpnGuardSnapshot? = null,
    val vpnChecking: Boolean = false,
    /** Result of an edge/VPN action whose effect is not visible in the lists above. */
    val edgeNotice: String? = null,
) {
    /** Newest-first log lines already rendered by the transport layer (redacted). */
    val logLines: List<String>
        get() = log.map { it.toLine() }
}

sealed interface DiagnosticsEvent : SettingsEvent {
    data class NetworkLogChanged(val entries: List<NetworkRequestLogEntry>) : DiagnosticsEvent
    data object ClearNetworkLogRequested : DiagnosticsEvent
    data object CopyNetworkLogRequested : DiagnosticsEvent
    data object DohCacheRequested : DiagnosticsEvent
    data class DohCacheLoaded(val entries: List<DohCacheEntry>) : DiagnosticsEvent
    data object ClearDohCacheRequested : DiagnosticsEvent
    data class OperationsChanged(val snapshot: OperationsSnapshot) : DiagnosticsEvent
    data class RetrySourceRequested(val source: SourceHealth) : DiagnosticsEvent
    data class ClearSourceDiagnosticRequested(val source: SourceHealth) : DiagnosticsEvent
    data class DiagnosticsNotice(val message: String?) : DiagnosticsEvent
}

/**
 * Reducer for [DiagnosticsEvent].
 *
 * Deliberately stateless about time: a retry/clear only marks [NetworkDiagnostics.busySourceId]
 * and waits for the repository emission (the source health flow) to change, so the UI never
 * claims a repair that did not happen.
 */
internal object SettingsNetworkDiagnosticsReducer {

    fun reduce(state: SettingsState, event: DiagnosticsEvent): SettingsReduction =
        when (event) {
            is DiagnosticsEvent.NetworkLogChanged -> withDiagnostics(state) {
                it.copy(log = event.entries)
            }
            DiagnosticsEvent.ClearNetworkLogRequested -> SettingsReduction(
                state.copy(diagnostics = state.diagnostics.copy(notice = null)),
                listOf(SettingsEffect.ClearRequestLog),
            )
            DiagnosticsEvent.CopyNetworkLogRequested -> SettingsReduction(
                state,
                listOf(SettingsEffect.CopyText(
                    ai.saniou.thread.network.NetworkRequestLog.exportTextOf(state.diagnostics.log),
                )),
            )
            DiagnosticsEvent.DohCacheRequested -> SettingsReduction(
                state.copy(diagnostics = state.diagnostics.copy(cacheLoading = true)),
                listOf(SettingsEffect.LoadDohCache),
            )
            is DiagnosticsEvent.DohCacheLoaded -> withDiagnostics(state) {
                it.copy(cache = event.entries, cacheLoading = false)
            }
            DiagnosticsEvent.ClearDohCacheRequested -> SettingsReduction(
                state.copy(diagnostics = state.diagnostics.copy(cacheLoading = true)),
                listOf(SettingsEffect.ClearDohCache),
            )
            is DiagnosticsEvent.OperationsChanged -> withDiagnostics(state) {
                it.copy(operations = event.snapshot)
            }
            is DiagnosticsEvent.RetrySourceRequested -> SettingsReduction(
                state.copy(
                    diagnostics = state.diagnostics.copy(
                        busySourceId = event.source.id,
                        notice = null,
                    ),
                ),
                listOf(SettingsEffect.RefreshSource(event.source.id, event.source.kind)),
            )
            is DiagnosticsEvent.ClearSourceDiagnosticRequested -> SettingsReduction(
                state.copy(
                    diagnostics = state.diagnostics.copy(
                        busySourceId = event.source.id,
                        notice = null,
                    ),
                ),
                listOf(SettingsEffect.ClearSourceDiagnostic(event.source.id)),
            )
            is DiagnosticsEvent.DiagnosticsNotice -> withDiagnostics(state) {
                it.copy(busySourceId = null, notice = event.message)
            }
        }

    private fun withDiagnostics(
        state: SettingsState,
        update: (NetworkDiagnostics) -> NetworkDiagnostics,
    ): SettingsReduction {
        val next = update(state.diagnostics)
        return SettingsReduction(
            if (next == state.diagnostics) state else state.copy(diagnostics = next),
        )
    }
}
