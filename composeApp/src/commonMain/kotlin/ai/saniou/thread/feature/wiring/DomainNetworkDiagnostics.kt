package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.network.SettingsNetworkPolicyStore
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.network.NetworkRequestLog
import ai.saniou.thread.network.NetworkRequestLogEntry
import ai.saniou.thread.network.doh.DohCacheEntry
import ai.saniou.thread.network.edge.EdgeOrderSnapshot
import ai.saniou.thread.network.vpn.VpnGuardSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Production 网络诊断 port: the same log/cache/health objects the transport and the refresh
 * coordinator use.
 *
 * Retry and clear go through `ProductActionExecutor`, the executor Home's activity rows use,
 * so a repair from Settings performs exactly the same refresh/cleanup as a repair from Home.
 * Nothing here synthesizes a "repaired" state: the UI waits for the source health flow to
 * change, which only the repository can do.
 */
class DomainNetworkDiagnostics(
    private val policyStore: SettingsNetworkPolicyStore?,
    private val operationsRepository: OperationsRepository?,
    private val productActionExecutor: ProductActionExecutor?,
    private val requestLog: NetworkRequestLog = NetworkRequestLog.shared,
) {
    fun observeLog(): Flow<List<NetworkRequestLogEntry>> = requestLog.entries

    fun clearLog() {
        requestLog.clear()
    }

    suspend fun dohCache(): Result<List<DohCacheEntry>> = runCatching {
        policyStore?.entries() ?: emptyList()
    }

    suspend fun clearDohCache(): Result<Unit> = runCatching {
        policyStore?.clear()
    }

    /** Measured orders the engine holds; empty when the target cannot probe. */
    suspend fun edgeOrders(): Result<List<EdgeOrderSnapshot>> = runCatching {
        policyStore?.edgeOrders().orEmpty()
    }

    suspend fun clearEdgeOrders(): Result<Unit> = runCatching {
        policyStore?.clearEdgeOrders()
    }

    fun observeVpnGuard(): Flow<VpnGuardSnapshot> = policyStore?.vpnSnapshot ?: emptyFlow()

    suspend fun refreshVpnGuard(): Result<VpnGuardSnapshot> = runCatching {
        policyStore?.refreshVpn()
            ?: throw IllegalStateException("VPN 检测未接线")
    }

    fun observeOperations(): Flow<OperationsSnapshot> =
        operationsRepository?.observe() ?: emptyFlow()

    suspend fun refreshSource(sourceId: String, kind: ContentSourceKind): Result<Unit> =
        execute(ProductActionType.REFRESH_SOURCE, sourceId, kind)

    suspend fun clearSourceDiagnostic(sourceId: String): Result<Unit> =
        execute(ProductActionType.CLEAR_SOURCE_DIAGNOSTIC, sourceId, null)

    private suspend fun execute(
        type: ProductActionType,
        sourceId: String,
        kind: ContentSourceKind?,
    ): Result<Unit> {
        val executor = productActionExecutor
            ?: return Result.failure(IllegalStateException("来源操作未接线"))
        return executor.execute(
            ProductActionRequest(type = type, sourceId = sourceId, sourceKind = kind),
        ).map { }
    }
}
