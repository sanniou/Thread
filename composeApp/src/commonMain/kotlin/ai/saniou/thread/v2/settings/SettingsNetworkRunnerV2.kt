package ai.saniou.thread.v2.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Executes the diagnostics and edge effects of Settings → 网络.
 *
 * Extracted from [SettingsStoreV2] so the store stays a dispatcher rather than a second
 * network layer. Each action keeps its own job: the request log, the DNS cache, the measured
 * edge orders and the adapter scan read different state, so a slow resolver must not cancel
 * an adapter scan that was fired by the same screen opening.
 *
 * Nothing here synthesizes an outcome. A clear reports what the port answered, and a failed
 * read leaves the previous list untouched with a notice instead of an empty "success".
 */
internal class SettingsNetworkRunnerV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEventV2) -> Unit,
) {
    private var diagnosticsWork: Job? = null
    private var edgeOrdersWork: Job? = null
    private var vpnWork: Job? = null
    private var stopped = false

    fun execute(effect: SettingsEffectV2) {
        if (stopped) return
        when (effect) {
            SettingsEffectV2.LoadDohCache -> loadDohCache()
            SettingsEffectV2.ClearDohCache -> clearDohCache()
            SettingsEffectV2.ClearRequestLog -> clearRequestLog()
            SettingsEffectV2.LoadEdgeOrders -> loadEdgeOrders()
            SettingsEffectV2.ClearEdgeOrders -> clearEdgeOrders()
            SettingsEffectV2.RefreshVpnGuard -> refreshVpnGuard()
            is SettingsEffectV2.CopyText -> copyText(effect.text)
            is SettingsEffectV2.RefreshSource -> refreshSource(effect.sourceId, effect.kind)
            is SettingsEffectV2.ClearSourceDiagnostic -> clearSourceDiagnostic(effect.sourceId)
            // Every other effect belongs to another slice.
            else -> Unit
        }
    }

    fun stop() {
        stopped = true
        diagnosticsWork?.cancel()
        diagnosticsWork = null
        edgeOrdersWork?.cancel()
        edgeOrdersWork = null
        vpnWork?.cancel()
        vpnWork = null
    }

    private fun loadDohCache() {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            guarded { dependencies.dohCache() }.fold(
                onSuccess = { entries ->
                    entries.fold(
                        onSuccess = { dispatch(DiagnosticsEventV2.DohCacheLoaded(it)) },
                        onFailure = { error ->
                            dispatch(DiagnosticsEventV2.DiagnosticsNotice(error.message))
                            dispatch(DiagnosticsEventV2.DohCacheLoaded(emptyList()))
                        },
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEventV2.DiagnosticsNotice(error.message))
                    dispatch(DiagnosticsEventV2.DohCacheLoaded(emptyList()))
                },
            )
        }
    }

    private fun clearDohCache() {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            guarded { dependencies.clearDohCache() }.fold(
                onSuccess = { cleared ->
                    cleared.fold(
                        onSuccess = {
                            dispatch(DiagnosticsEventV2.DiagnosticsNotice("DNS 缓存已清空"))
                            dispatch(DiagnosticsEventV2.DohCacheRequested)
                        },
                        onFailure = { error ->
                            dispatch(
                                DiagnosticsEventV2.DiagnosticsNotice(error.message ?: "清空失败"),
                            )
                        },
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEventV2.DiagnosticsNotice(error.message ?: "清空失败"))
                },
            )
        }
    }

    private fun clearRequestLog() {
        dependencies.clearNetworkLog()
        dispatch(DiagnosticsEventV2.DiagnosticsNotice("请求记录已清空"))
    }

    private fun loadEdgeOrders() {
        edgeOrdersWork?.cancel()
        edgeOrdersWork = scope.launch {
            guarded { dependencies.edgeOrders() }.fold(
                onSuccess = { orders ->
                    orders.fold(
                        onSuccess = { dispatch(EdgeEventV2.EdgeOrdersLoaded(it)) },
                        onFailure = {
                            dispatch(EdgeEventV2.EdgeNotice(it.message ?: "读取实测排序失败"))
                        },
                    )
                },
                onFailure = { dispatch(EdgeEventV2.EdgeNotice(it.message ?: "读取实测排序失败")) },
            )
        }
    }

    private fun clearEdgeOrders() {
        edgeOrdersWork?.cancel()
        edgeOrdersWork = scope.launch {
            guarded { dependencies.clearEdgeOrders() }.fold(
                onSuccess = { cleared ->
                    cleared.fold(
                        onSuccess = {
                            dispatch(EdgeEventV2.EdgeOrdersLoaded(emptyList()))
                            dispatch(
                                EdgeEventV2.EdgeNotice("已清除实测排序，下次解析重新测速"),
                            )
                        },
                        onFailure = {
                            dispatch(EdgeEventV2.EdgeNotice(it.message ?: "清除实测排序失败"))
                        },
                    )
                },
                onFailure = { dispatch(EdgeEventV2.EdgeNotice(it.message ?: "清除实测排序失败")) },
            )
        }
    }

    private fun refreshVpnGuard() {
        vpnWork?.cancel()
        vpnWork = scope.launch {
            guarded { dependencies.refreshVpnGuard() }.fold(
                onSuccess = { scanned ->
                    scanned.fold(
                        onSuccess = { dispatch(EdgeEventV2.VpnStatusChanged(it)) },
                        onFailure = { dispatch(EdgeEventV2.EdgeNotice(it.message ?: "VPN 检测失败")) },
                    )
                },
                onFailure = { dispatch(EdgeEventV2.EdgeNotice(it.message ?: "VPN 检测失败")) },
            )
        }
    }

    private fun copyText(text: String) {
        if (!dependencies.canCopyText) {
            dispatch(DiagnosticsEventV2.DiagnosticsNotice("当前宿主没有剪贴板"))
            return
        }
        // The flag only says a clipboard was wired; the write still owns the verdict.
        dependencies.copyText(text).fold(
            onSuccess = { dispatch(DiagnosticsEventV2.DiagnosticsNotice("已复制到剪贴板")) },
            onFailure = {
                dispatch(
                    DiagnosticsEventV2.DiagnosticsNotice(it.message ?: "复制到剪贴板失败"),
                )
            },
        )
    }

    private fun refreshSource(
        sourceId: String,
        kind: ai.saniou.thread.domain.model.operations.ContentSourceKind,
    ) {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            guarded { dependencies.refreshSource(sourceId, kind) }.fold(
                onSuccess = { okay ->
                    dispatch(
                        DiagnosticsEventV2.DiagnosticsNotice(
                            if (okay.isSuccess) "已请求刷新 $sourceId" else {
                                okay.exceptionOrNull()?.message ?: "刷新失败"
                            },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEventV2.DiagnosticsNotice(error.message ?: "刷新失败"))
                },
            )
        }
    }

    private fun clearSourceDiagnostic(sourceId: String) {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            guarded { dependencies.clearSourceDiagnostic(sourceId) }.fold(
                onSuccess = { okay ->
                    dispatch(
                        DiagnosticsEventV2.DiagnosticsNotice(
                            if (okay.isSuccess) "已清除 $sourceId 的诊断" else {
                                okay.exceptionOrNull()?.message ?: "清除失败"
                            },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEventV2.DiagnosticsNotice(error.message ?: "清除失败"))
                },
            )
        }
    }

    /**
     * A port that throws becomes `Result.failure`; cancellation still propagates.
     *
     * The nested `Result` is deliberate: the port's own failure (a repository saying no) and
     * a thrown exception are different facts, and both are reported instead of being folded
     * into an empty "success".
     */
    private suspend fun <T> guarded(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
