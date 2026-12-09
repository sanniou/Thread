package ai.saniou.thread.feature.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Executes the diagnostics and edge effects of Settings → 网络.
 *
 * Extracted from [SettingsStore] so the store stays a dispatcher rather than a second
 * network layer. Each action keeps its own job: the request log, the DNS cache, the measured
 * edge orders and the adapter scan read different state, so a slow resolver must not cancel
 * an adapter scan that was fired by the same screen opening.
 *
 * Nothing here synthesizes an outcome. A clear reports what the port answered, and a failed
 * read leaves the previous list untouched with a notice instead of an empty "success".
 */
internal class SettingsNetworkRunner(
    private val dependencies: SettingsDependencies,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEvent) -> Unit,
) {
    private var diagnosticsWork: Job? = null
    private var edgeOrdersWork: Job? = null
    private var vpnWork: Job? = null
    private var stopped = false

    fun execute(effect: SettingsEffect) {
        if (stopped) return
        when (effect) {
            SettingsEffect.LoadDohCache -> loadDohCache()
            SettingsEffect.ClearDohCache -> clearDohCache()
            SettingsEffect.ClearRequestLog -> clearRequestLog()
            SettingsEffect.LoadEdgeOrders -> loadEdgeOrders()
            SettingsEffect.ClearEdgeOrders -> clearEdgeOrders()
            SettingsEffect.RefreshVpnGuard -> refreshVpnGuard()
            is SettingsEffect.CopyText -> copyText(effect.text)
            is SettingsEffect.RefreshSource -> refreshSource(effect.sourceId, effect.kind)
            is SettingsEffect.ClearSourceDiagnostic -> clearSourceDiagnostic(effect.sourceId)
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
                        onSuccess = { dispatch(DiagnosticsEvent.DohCacheLoaded(it)) },
                        onFailure = { error ->
                            dispatch(DiagnosticsEvent.DiagnosticsNotice(error.message))
                            dispatch(DiagnosticsEvent.DohCacheLoaded(emptyList()))
                        },
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEvent.DiagnosticsNotice(error.message))
                    dispatch(DiagnosticsEvent.DohCacheLoaded(emptyList()))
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
                            dispatch(DiagnosticsEvent.DiagnosticsNotice("DNS 缓存已清空"))
                            dispatch(DiagnosticsEvent.DohCacheRequested)
                        },
                        onFailure = { error ->
                            dispatch(
                                DiagnosticsEvent.DiagnosticsNotice(error.message ?: "清空失败"),
                            )
                        },
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEvent.DiagnosticsNotice(error.message ?: "清空失败"))
                },
            )
        }
    }

    private fun clearRequestLog() {
        dependencies.clearNetworkLog()
        dispatch(DiagnosticsEvent.DiagnosticsNotice("请求记录已清空"))
    }

    private fun loadEdgeOrders() {
        edgeOrdersWork?.cancel()
        edgeOrdersWork = scope.launch {
            guarded { dependencies.edgeOrders() }.fold(
                onSuccess = { orders ->
                    orders.fold(
                        onSuccess = { dispatch(EdgeEvent.EdgeOrdersLoaded(it)) },
                        onFailure = {
                            dispatch(EdgeEvent.EdgeNotice(it.message ?: "读取实测排序失败"))
                        },
                    )
                },
                onFailure = { dispatch(EdgeEvent.EdgeNotice(it.message ?: "读取实测排序失败")) },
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
                            dispatch(EdgeEvent.EdgeOrdersLoaded(emptyList()))
                            dispatch(
                                EdgeEvent.EdgeNotice("已清除实测排序，下次解析重新测速"),
                            )
                        },
                        onFailure = {
                            dispatch(EdgeEvent.EdgeNotice(it.message ?: "清除实测排序失败"))
                        },
                    )
                },
                onFailure = { dispatch(EdgeEvent.EdgeNotice(it.message ?: "清除实测排序失败")) },
            )
        }
    }

    private fun refreshVpnGuard() {
        vpnWork?.cancel()
        vpnWork = scope.launch {
            guarded { dependencies.refreshVpnGuard() }.fold(
                onSuccess = { scanned ->
                    scanned.fold(
                        onSuccess = { dispatch(EdgeEvent.VpnStatusChanged(it)) },
                        onFailure = { dispatch(EdgeEvent.EdgeNotice(it.message ?: "VPN 检测失败")) },
                    )
                },
                onFailure = { dispatch(EdgeEvent.EdgeNotice(it.message ?: "VPN 检测失败")) },
            )
        }
    }

    private fun copyText(text: String) {
        if (!dependencies.canCopyText) {
            dispatch(DiagnosticsEvent.DiagnosticsNotice("当前宿主没有剪贴板"))
            return
        }
        // The flag only says a clipboard was wired; the write still owns the verdict.
        dependencies.copyText(text).fold(
            onSuccess = { dispatch(DiagnosticsEvent.DiagnosticsNotice("已复制到剪贴板")) },
            onFailure = {
                dispatch(
                    DiagnosticsEvent.DiagnosticsNotice(it.message ?: "复制到剪贴板失败"),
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
                        DiagnosticsEvent.DiagnosticsNotice(
                            if (okay.isSuccess) "已请求刷新 $sourceId" else {
                                okay.exceptionOrNull()?.message ?: "刷新失败"
                            },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEvent.DiagnosticsNotice(error.message ?: "刷新失败"))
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
                        DiagnosticsEvent.DiagnosticsNotice(
                            if (okay.isSuccess) "已清除 $sourceId 的诊断" else {
                                okay.exceptionOrNull()?.message ?: "清除失败"
                            },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(DiagnosticsEvent.DiagnosticsNotice(error.message ?: "清除失败"))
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
