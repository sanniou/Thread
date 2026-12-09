package ai.saniou.thread.feature.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Executes the transport and image-source effects of Settings → 网络: load/save the network
 * keys, the DoH and proxy diagnostics, and the CDN view/probe.
 *
 * Split out of [SettingsStore] so the store stays a dispatcher. The invariants it owns:
 * - one in-flight load per slice (a second `NetworkRequested` while a load runs is a no-op,
 *   not a second read that could land out of order);
 * - saves share one mutex, so two writes cannot interleave their keys;
 * - a diagnostic is cancellable: starting a new one drops the previous answer instead of
 *   letting a stale result overwrite the current endpoint.
 */
internal class SettingsNetworkTransportRunner(
    private val dependencies: SettingsDependencies,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEvent) -> Unit,
) {
    private val saveMutex = Mutex()
    private var networkLoad: Job? = null
    private var dohTest: Job? = null
    private var proxyTest: Job? = null
    private var cdnLoad: Job? = null
    private var cdnProbe: Job? = null
    private var stopped = false

    fun execute(effect: SettingsEffect) {
        if (stopped) return
        when (effect) {
            SettingsEffect.LoadNetwork -> loadNetwork()
            is SettingsEffect.SaveNetwork -> persistNetwork(effect)
            is SettingsEffect.TestDoh -> runDohTest(effect)
            is SettingsEffect.TestProxy -> runProxyTest(effect)
            SettingsEffect.LoadCdn -> loadCdn()
            is SettingsEffect.SaveCdn -> persistCdn(effect)
            is SettingsEffect.ProbeCdn -> runCdnProbe(effect)
            else -> Unit
        }
    }

    fun stop() {
        stopped = true
        listOf(networkLoad, dohTest, proxyTest, cdnLoad, cdnProbe).forEach { it?.cancel() }
        networkLoad = null
        dohTest = null
        proxyTest = null
        cdnLoad = null
        cdnProbe = null
    }

    private fun loadNetwork() {
        if (networkLoad != null) return
        networkLoad = scope.launch {
            guarded { dependencies.loadNetworkSettings() }.fold(
                onSuccess = { loaded ->
                    loaded.fold(
                        onSuccess = { dispatch(SettingsEvent.NetworkLoaded(it)) },
                        onFailure = {
                            dispatch(
                                SettingsEvent.NetworkLoadFailed(it.message ?: "读取网络设置失败"),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(SettingsEvent.NetworkLoadFailed(it.message ?: "读取网络设置失败"))
                },
            )
            networkLoad = null
        }
    }

    private fun persistNetwork(effect: SettingsEffect.SaveNetwork) {
        scope.launch {
            saveMutex.withLock {
                guarded { dependencies.saveNetworkSettings(effect.settings) }.fold(
                    onSuccess = { saved ->
                        saved.fold(
                            onSuccess = {
                                dispatch(
                                    SettingsEvent.NetworkSaveSucceeded(
                                        revision = effect.revision,
                                        saved = effect.settings,
                                    ),
                                )
                            },
                            onFailure = {
                                dispatch(
                                    SettingsEvent.NetworkSaveFailed(
                                        revision = effect.revision,
                                        message = it.message,
                                    ),
                                )
                            },
                        )
                    },
                    onFailure = {
                        dispatch(
                            SettingsEvent.NetworkSaveFailed(
                                revision = effect.revision,
                                message = it.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun runProxyTest(effect: SettingsEffect.TestProxy) {
        proxyTest?.cancel()
        proxyTest = scope.launch {
            guarded { dependencies.testProxy(effect.proxy) }.fold(
                onSuccess = { probed ->
                    probed.fold(
                        onSuccess = { result ->
                            dispatch(
                                SettingsEvent.ProxyTestSucceeded(
                                    effect.token,
                                    ProxyTestResult(
                                        success = result.success,
                                        statusCode = result.statusCode,
                                        latencyMillis = result.latencyMillis,
                                        detail = result.detail,
                                    ),
                                ),
                            )
                        },
                        onFailure = {
                            dispatch(
                                SettingsEvent.ProxyTestFailed(
                                    token = effect.token,
                                    message = it.message ?: "代理测试失败",
                                ),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(
                        SettingsEvent.ProxyTestFailed(
                            token = effect.token,
                            message = it.message ?: "代理测试失败",
                        ),
                    )
                },
            )
            proxyTest = null
        }
    }

    private fun loadCdn() {
        if (cdnLoad != null) return
        cdnLoad = scope.launch {
            guarded { dependencies.loadCdnSettings() }.fold(
                onSuccess = { payload ->
                    payload.fold(
                        onSuccess = { dispatch(CdnEvent.CdnLoaded(it)) },
                        onFailure = {
                            dispatch(CdnEvent.CdnFailed(it.message ?: "读取图片来源失败"))
                        },
                    )
                },
                onFailure = {
                    dispatch(CdnEvent.CdnFailed(it.message ?: "读取图片来源失败"))
                },
            )
            cdnLoad = null
        }
    }

    private fun persistCdn(effect: SettingsEffect.SaveCdn) {
        scope.launch {
            saveMutex.withLock {
                guarded { dependencies.saveCdnSettings(effect.settings) }.fold(
                    onSuccess = { payload ->
                        payload.fold(
                            onSuccess = {
                                dispatch(CdnEvent.CdnSaveSucceeded(effect.revision, it))
                            },
                            onFailure = {
                                dispatch(CdnEvent.CdnSaveFailed(effect.revision, it.message))
                            },
                        )
                    },
                    onFailure = {
                        dispatch(CdnEvent.CdnSaveFailed(effect.revision, it.message))
                    },
                )
            }
        }
    }

    private fun runCdnProbe(effect: SettingsEffect.ProbeCdn) {
        cdnProbe?.cancel()
        cdnProbe = scope.launch {
            guarded { dependencies.probeCdnHost(effect.url) }.fold(
                onSuccess = { outcome ->
                    outcome.fold(
                        onSuccess = { probe ->
                            val status = probe.statusCode
                            if (status == null) {
                                dispatch(
                                    CdnEvent.CdnProbeFailed(
                                        effect.token,
                                        effect.url,
                                        probe.message,
                                    ),
                                )
                            } else {
                                dispatch(
                                    CdnEvent.CdnProbeSucceeded(
                                        token = effect.token,
                                        url = effect.url,
                                        statusCode = status,
                                        latencyMillis = probe.latencyMillis,
                                    ),
                                )
                            }
                        },
                        onFailure = {
                            dispatch(
                                CdnEvent.CdnProbeFailed(
                                    effect.token,
                                    effect.url,
                                    it.message ?: "测试失败",
                                ),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(
                        CdnEvent.CdnProbeFailed(
                            effect.token,
                            effect.url,
                            it.message ?: "测试失败",
                        ),
                    )
                },
            )
            cdnProbe = null
        }
    }

    /**
     * Runs at most one DoH diagnostic at a time: a new request cancels the previous one, so a
     * slow resolver cannot deliver an answer for an endpoint the user has left.
     */
    private fun runDohTest(effect: SettingsEffect.TestDoh) {
        dohTest?.cancel()
        dohTest = scope.launch {
            guarded { dependencies.testDoh(effect.provider, effect.customUrl) }.fold(
                onSuccess = { tested ->
                    tested.fold(
                        onSuccess = { dispatch(SettingsEvent.TestDohSucceeded(effect.token, it)) },
                        onFailure = {
                            dispatch(
                                SettingsEvent.TestDohFailed(
                                    token = effect.token,
                                    message = it.message ?: "解析测试失败",
                                ),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(
                        SettingsEvent.TestDohFailed(
                            token = effect.token,
                            message = it.message ?: "解析测试失败",
                        ),
                    )
                },
            )
            dohTest = null
        }
    }

    /** A port that throws becomes `Result.failure`; cancellation still propagates. */
    private suspend fun <T> guarded(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
