package ai.saniou.thread.v2.settings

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
 * Split out of [SettingsStoreV2] so the store stays a dispatcher. The invariants it owns:
 * - one in-flight load per slice (a second `NetworkRequested` while a load runs is a no-op,
 *   not a second read that could land out of order);
 * - saves share one mutex, so two writes cannot interleave their keys;
 * - a diagnostic is cancellable: starting a new one drops the previous answer instead of
 *   letting a stale result overwrite the current endpoint.
 */
internal class SettingsNetworkTransportRunnerV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEventV2) -> Unit,
) {
    private val saveMutex = Mutex()
    private var networkLoad: Job? = null
    private var dohTest: Job? = null
    private var proxyTest: Job? = null
    private var cdnLoad: Job? = null
    private var cdnProbe: Job? = null
    private var stopped = false

    fun execute(effect: SettingsEffectV2) {
        if (stopped) return
        when (effect) {
            SettingsEffectV2.LoadNetwork -> loadNetwork()
            is SettingsEffectV2.SaveNetwork -> persistNetwork(effect)
            is SettingsEffectV2.TestDoh -> runDohTest(effect)
            is SettingsEffectV2.TestProxy -> runProxyTest(effect)
            SettingsEffectV2.LoadCdn -> loadCdn()
            is SettingsEffectV2.SaveCdn -> persistCdn(effect)
            is SettingsEffectV2.ProbeCdn -> runCdnProbe(effect)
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
                        onSuccess = { dispatch(SettingsEventV2.NetworkLoaded(it)) },
                        onFailure = {
                            dispatch(
                                SettingsEventV2.NetworkLoadFailed(it.message ?: "读取网络设置失败"),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(SettingsEventV2.NetworkLoadFailed(it.message ?: "读取网络设置失败"))
                },
            )
            networkLoad = null
        }
    }

    private fun persistNetwork(effect: SettingsEffectV2.SaveNetwork) {
        scope.launch {
            saveMutex.withLock {
                guarded { dependencies.saveNetworkSettings(effect.settings) }.fold(
                    onSuccess = { saved ->
                        saved.fold(
                            onSuccess = {
                                dispatch(
                                    SettingsEventV2.NetworkSaveSucceeded(
                                        revision = effect.revision,
                                        saved = effect.settings,
                                    ),
                                )
                            },
                            onFailure = {
                                dispatch(
                                    SettingsEventV2.NetworkSaveFailed(
                                        revision = effect.revision,
                                        message = it.message,
                                    ),
                                )
                            },
                        )
                    },
                    onFailure = {
                        dispatch(
                            SettingsEventV2.NetworkSaveFailed(
                                revision = effect.revision,
                                message = it.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun runProxyTest(effect: SettingsEffectV2.TestProxy) {
        proxyTest?.cancel()
        proxyTest = scope.launch {
            guarded { dependencies.testProxy(effect.proxy) }.fold(
                onSuccess = { probed ->
                    probed.fold(
                        onSuccess = { result ->
                            dispatch(
                                SettingsEventV2.ProxyTestSucceeded(
                                    effect.token,
                                    ProxyTestResultV2(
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
                                SettingsEventV2.ProxyTestFailed(
                                    token = effect.token,
                                    message = it.message ?: "代理测试失败",
                                ),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(
                        SettingsEventV2.ProxyTestFailed(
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
                        onSuccess = { dispatch(CdnEventV2.CdnLoaded(it)) },
                        onFailure = {
                            dispatch(CdnEventV2.CdnFailed(it.message ?: "读取图片来源失败"))
                        },
                    )
                },
                onFailure = {
                    dispatch(CdnEventV2.CdnFailed(it.message ?: "读取图片来源失败"))
                },
            )
            cdnLoad = null
        }
    }

    private fun persistCdn(effect: SettingsEffectV2.SaveCdn) {
        scope.launch {
            saveMutex.withLock {
                guarded { dependencies.saveCdnSettings(effect.settings) }.fold(
                    onSuccess = { payload ->
                        payload.fold(
                            onSuccess = {
                                dispatch(CdnEventV2.CdnSaveSucceeded(effect.revision, it))
                            },
                            onFailure = {
                                dispatch(CdnEventV2.CdnSaveFailed(effect.revision, it.message))
                            },
                        )
                    },
                    onFailure = {
                        dispatch(CdnEventV2.CdnSaveFailed(effect.revision, it.message))
                    },
                )
            }
        }
    }

    private fun runCdnProbe(effect: SettingsEffectV2.ProbeCdn) {
        cdnProbe?.cancel()
        cdnProbe = scope.launch {
            guarded { dependencies.probeCdnHost(effect.url) }.fold(
                onSuccess = { outcome ->
                    outcome.fold(
                        onSuccess = { probe ->
                            val status = probe.statusCode
                            if (status == null) {
                                dispatch(
                                    CdnEventV2.CdnProbeFailed(
                                        effect.token,
                                        effect.url,
                                        probe.message,
                                    ),
                                )
                            } else {
                                dispatch(
                                    CdnEventV2.CdnProbeSucceeded(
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
                                CdnEventV2.CdnProbeFailed(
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
                        CdnEventV2.CdnProbeFailed(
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
    private fun runDohTest(effect: SettingsEffectV2.TestDoh) {
        dohTest?.cancel()
        dohTest = scope.launch {
            guarded { dependencies.testDoh(effect.provider, effect.customUrl) }.fold(
                onSuccess = { tested ->
                    tested.fold(
                        onSuccess = { dispatch(SettingsEventV2.TestDohSucceeded(effect.token, it)) },
                        onFailure = {
                            dispatch(
                                SettingsEventV2.TestDohFailed(
                                    token = effect.token,
                                    message = it.message ?: "解析测试失败",
                                ),
                            )
                        },
                    )
                },
                onFailure = {
                    dispatch(
                        SettingsEventV2.TestDohFailed(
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
