package ai.saniou.thread.v2.settings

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
data class NetworkDiagnosticsV2(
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

sealed interface DiagnosticsEventV2 : SettingsEventV2 {
    data class NetworkLogChanged(val entries: List<NetworkRequestLogEntry>) : DiagnosticsEventV2
    data object ClearNetworkLogRequested : DiagnosticsEventV2
    data object CopyNetworkLogRequested : DiagnosticsEventV2
    data object DohCacheRequested : DiagnosticsEventV2
    data class DohCacheLoaded(val entries: List<DohCacheEntry>) : DiagnosticsEventV2
    data object ClearDohCacheRequested : DiagnosticsEventV2
    data class OperationsChanged(val snapshot: OperationsSnapshot) : DiagnosticsEventV2
    data class RetrySourceRequested(val source: SourceHealth) : DiagnosticsEventV2
    data class ClearSourceDiagnosticRequested(val source: SourceHealth) : DiagnosticsEventV2
    data class DiagnosticsNotice(val message: String?) : DiagnosticsEventV2
}

/**
 * Reducer for [DiagnosticsEventV2].
 *
 * Deliberately stateless about time: a retry/clear only marks [NetworkDiagnosticsV2.busySourceId]
 * and waits for the repository emission (the source health flow) to change, so the UI never
 * claims a repair that did not happen.
 */
internal object SettingsNetworkDiagnosticsReducerV2 {

    fun reduce(state: SettingsStateV2, event: DiagnosticsEventV2): SettingsReductionV2 =
        when (event) {
            is DiagnosticsEventV2.NetworkLogChanged -> withDiagnostics(state) {
                it.copy(log = event.entries)
            }
            DiagnosticsEventV2.ClearNetworkLogRequested -> SettingsReductionV2(
                state.copy(diagnostics = state.diagnostics.copy(notice = null)),
                listOf(SettingsEffectV2.ClearRequestLog),
            )
            DiagnosticsEventV2.CopyNetworkLogRequested -> SettingsReductionV2(
                state,
                listOf(SettingsEffectV2.CopyText(
                    ai.saniou.thread.network.NetworkRequestLog.exportTextOf(state.diagnostics.log),
                )),
            )
            DiagnosticsEventV2.DohCacheRequested -> SettingsReductionV2(
                state.copy(diagnostics = state.diagnostics.copy(cacheLoading = true)),
                listOf(SettingsEffectV2.LoadDohCache),
            )
            is DiagnosticsEventV2.DohCacheLoaded -> withDiagnostics(state) {
                it.copy(cache = event.entries, cacheLoading = false)
            }
            DiagnosticsEventV2.ClearDohCacheRequested -> SettingsReductionV2(
                state.copy(diagnostics = state.diagnostics.copy(cacheLoading = true)),
                listOf(SettingsEffectV2.ClearDohCache),
            )
            is DiagnosticsEventV2.OperationsChanged -> withDiagnostics(state) {
                it.copy(operations = event.snapshot)
            }
            is DiagnosticsEventV2.RetrySourceRequested -> SettingsReductionV2(
                state.copy(
                    diagnostics = state.diagnostics.copy(
                        busySourceId = event.source.id,
                        notice = null,
                    ),
                ),
                listOf(SettingsEffectV2.RefreshSource(event.source.id, event.source.kind)),
            )
            is DiagnosticsEventV2.ClearSourceDiagnosticRequested -> SettingsReductionV2(
                state.copy(
                    diagnostics = state.diagnostics.copy(
                        busySourceId = event.source.id,
                        notice = null,
                    ),
                ),
                listOf(SettingsEffectV2.ClearSourceDiagnostic(event.source.id)),
            )
            is DiagnosticsEventV2.DiagnosticsNotice -> withDiagnostics(state) {
                it.copy(busySourceId = null, notice = event.message)
            }
        }

    private fun withDiagnostics(
        state: SettingsStateV2,
        update: (NetworkDiagnosticsV2) -> NetworkDiagnosticsV2,
    ): SettingsReductionV2 {
        val next = update(state.diagnostics)
        return SettingsReductionV2(
            if (next == state.diagnostics) state else state.copy(diagnostics = next),
        )
    }
}
