package ai.saniou.thread.v2.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * Executes [SettingsEffectV2]s and owns Settings state.
 *
 * Observation starts once and stays alive for the holder's scope, so preferences
 * saved from the legacy settings surface are still applied while v2 is open.
 * Persistence is serialized with a [Mutex]; revision checks live in the reducer.
 * Appearance and network saves use separate mutexes: a slow network write must not
 * delay a theme change, and the two slices roll back independently.
 *
 * [stop] cancels the observation, any in-flight diagnostic and closes the port's
 * adapter (the DoH HTTP client) so the store does not leak its socket pool.
 */
class SettingsStoreV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SettingsStateV2 = SettingsStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SettingsStateV2> = mutableState.asStateFlow()

    private var observation: Job? = null
    private var webDavObservation: Job? = null
    private var engineHealth: Job? = null
    private var networkLoad: Job? = null
    private var dohTest: Job? = null
    private var proxyTest: Job? = null
    private var cdnLoad: Job? = null
    private var cdnSave: Job? = null
    private var cdnProbe: Job? = null
    private var requestLogObservation: Job? = null
    private var operationsObservation: Job? = null
    private var diagnosticsWork: Job? = null
    private var stopped = false
    private val saveMutex = Mutex()
    private val networkSaveMutex = Mutex()
    // Backup and storage run their own I/O (WebDAV, file dialogs, deletes) through
    // dedicated runners with their own mutexes; see SettingsBackupRunnerV2 and
    // SettingsStorageRunnerV2.
    private val backupRunner = SettingsBackupRunnerV2(dependencies, scope) { dispatch(it) }
    private val storageRunner = SettingsStorageRunnerV2(dependencies, scope) { dispatch(it) }
    // 屏蔽规则 writes have their own mutex and runner: a rule write must not delay a
    // theme change, and its failure must not roll one back.
    private val blockRunner = SettingsBlockRunnerV2(dependencies, scope) { dispatch(it) }

    fun start() {
        if (observation != null) return
        observation = scope.launch {
            dependencies.observe()
                .catch { error ->
                    dispatch(
                        SettingsEventV2.PreferencesFailed(
                            error.message ?: "读取外观设置失败",
                        ),
                    )
                }
                .collect { preferences ->
                    dispatch(SettingsEventV2.PreferencesLoaded(preferences))
                }
        }
        dispatch(SettingsEventV2.SourcesRequested)
        dispatch(SettingsEventV2.NetworkRequested)
        dispatch(SettingsStorageEventV2.StorageRequested)
        dispatch(SettingsStorageEventV2.PreferencesRequested)
        dispatch(SettingsBlockEventV2.BlocksRequested)
        dispatch(
            SettingsBackupEventV2.CapabilitiesObserved(
                canSaveFile = dependencies.canSaveExportFile,
                canCopyText = dependencies.canCopyText,
                canReadFile = dependencies.canReadImportFile,
            ),
        )
        // The stored WebDAV config is observed like appearance: the repository is the
        // truth, so a config saved elsewhere shows up here without a manual reload.
        webDavObservation = scope.launch {
            dependencies.observeWebDavConfig()
                .catch { error ->
                    dispatch(
                        SettingsBackupEventV2.ConfigObserveFailed(
                            error.message ?: "读取 WebDAV 配置失败",
                        ),
                    )
                }
                .collect { config ->
                    dispatch(SettingsBackupEventV2.ConfigObserved(config))
                }
        }
        // Real resolver attempts from the shared engine policy; the page renders the
        // last provider/latency instead of inventing a "connected" state.
        engineHealth = scope.launch {
            dependencies.observeDohHealth().collect { snapshot ->
                dispatch(SettingsEventV2.EngineHealthChanged(snapshot))
            }
        }
        // The request log is a process-wide ring buffer: collect it here so the diagnostics
        // list is the same log the transport writes, not a copy that can drift.
        requestLogObservation = scope.launch {
            dependencies.observeNetworkLog()
                .catch { emit(emptyList()) }
                .collect { entries -> dispatch(DiagnosticsEventV2.NetworkLogChanged(entries)) }
        }
        operationsObservation = scope.launch {
            dependencies.observeOperations()
                .catch { emit(ai.saniou.thread.domain.model.operations.OperationsSnapshot()) }
                .collect { snapshot -> dispatch(DiagnosticsEventV2.OperationsChanged(snapshot)) }
        }
    }

    /** Idempotent: repeated calls after disposal do nothing. */
    fun stop() {
        if (stopped) return
        stopped = true
        observation?.cancel()
        observation = null
        webDavObservation?.cancel()
        webDavObservation = null
        backupRunner.stop()
        storageRunner.stop()
        engineHealth?.cancel()
        engineHealth = null
        networkLoad?.cancel()
        networkLoad = null
        dohTest?.cancel()
        dohTest = null
        proxyTest?.cancel()
        proxyTest = null
        cdnLoad?.cancel()
        cdnLoad = null
        cdnSave?.cancel()
        cdnSave = null
        cdnProbe?.cancel()
        cdnProbe = null
        requestLogObservation?.cancel()
        requestLogObservation = null
        operationsObservation?.cancel()
        operationsObservation = null
        diagnosticsWork?.cancel()
        diagnosticsWork = null
        runCatching { dependencies.close() }
    }

    fun dispatch(event: SettingsEventV2) {
        if (stopped) return
        val reduction = SettingsReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SettingsEffectV2) {
        when (effect) {
            is SettingsEffectV2.Save -> persist(effect)
            is SettingsEffectV2.Reset -> reset(effect)
            SettingsEffectV2.LoadSources -> loadSources()
            SettingsEffectV2.LoadNetwork -> loadNetwork()
            is SettingsEffectV2.SaveNetwork -> persistNetwork(effect)
            is SettingsEffectV2.TestDoh -> runDohTest(effect)
            is SettingsEffectV2.TestProxy -> runProxyTest(effect)
            SettingsEffectV2.LoadCdn -> loadCdn()
            is SettingsEffectV2.SaveCdn -> persistCdn(effect)
            is SettingsEffectV2.ProbeCdn -> runCdnProbe(effect)
            SettingsEffectV2.LoadDohCache -> loadDohCache()
            SettingsEffectV2.ClearDohCache -> clearDohCache()
            SettingsEffectV2.ClearRequestLog -> clearRequestLog()
            is SettingsEffectV2.CopyText -> copyText(effect.text)
            is SettingsEffectV2.RefreshSource -> refreshSource(effect)
            is SettingsEffectV2.ClearSourceDiagnostic -> clearSourceDiagnostic(effect)
            is SettingsBackupEffectV2 -> backupRunner.execute(effect)
            is SettingsStorageEffectV2 -> storageRunner.execute(effect)
            SettingsEffectV2.LoadBlocks -> blockRunner.execute(effect)
            is SettingsEffectV2.BlockWrite -> blockRunner.execute(effect)
        }
    }

    private fun persist(effect: SettingsEffectV2.Save) {
        scope.launch {
            saveMutex.withLock {
                val result = runCatching { dependencies.save(effect.preferences) }
                    .getOrElse { Result.failure(it) }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEventV2.SaveSucceeded(
                                revision = effect.revision,
                                saved = SettingsSnapshotV2(
                                    effect.preferences,
                                    effect.themeSelection,
                                ),
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEventV2.SaveFailed(
                                revision = effect.revision,
                                message = error.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun reset(effect: SettingsEffectV2.Reset) {
        scope.launch {
            saveMutex.withLock {
                val result = runCatching { dependencies.resetAll() }
                    .getOrElse { Result.failure(it) }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEventV2.ResetSucceeded(
                                revision = effect.revision,
                                saved = SettingsSnapshotV2(
                                    effect.preferences,
                                    effect.themeSelection,
                                ),
                            ),
                        )
                        // The same reset wrote the network defaults; the slice must show
                        // them without claiming a separate "saved" banner.
                        dispatch(
                            SettingsEventV2.NetworkResetApplied(NetworkSettingsV2.Default),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEventV2.ResetFailed(
                                revision = effect.revision,
                                message = error.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    /** Synchronous by contract: the port returns the already-resolved catalog. */
    private fun loadSources() {
        runCatching { dependencies.sources() }
            .onSuccess { dispatch(SettingsEventV2.SourcesLoaded(it)) }
            .onFailure { error ->
                dispatch(
                    SettingsEventV2.SourcesFailed(
                        error.message ?: "读取来源目录失败",
                    ),
                )
            }
    }

    private fun loadNetwork() {
        if (networkLoad != null) return
        networkLoad = scope.launch {
            val result = try {
                dependencies.loadNetworkSettings()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { dispatch(SettingsEventV2.NetworkLoaded(it)) },
                onFailure = { error ->
                    dispatch(
                        SettingsEventV2.NetworkLoadFailed(
                            error.message ?: "读取网络设置失败",
                        ),
                    )
                },
            )
            networkLoad = null
        }
    }

    private fun persistNetwork(effect: SettingsEffectV2.SaveNetwork) {
        scope.launch {
            networkSaveMutex.withLock {
                val result = try {
                    dependencies.saveNetworkSettings(effect.settings)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    Result.failure(error)
                }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEventV2.NetworkSaveSucceeded(
                                revision = effect.revision,
                                saved = effect.settings,
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEventV2.NetworkSaveFailed(
                                revision = effect.revision,
                                message = error.message,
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
            val result = try {
                dependencies.testProxy(effect.proxy)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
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
                onFailure = { error ->
                    dispatch(
                        SettingsEventV2.ProxyTestFailed(
                            token = effect.token,
                            message = error.message ?: "代理测试失败",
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
            val result = try {
                dependencies.loadCdnSettings()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { dispatch(CdnEventV2.CdnLoaded(it)) },
                onFailure = { error ->
                    dispatch(CdnEventV2.CdnFailed(error.message ?: "读取图片来源失败"))
                },
            )
            cdnLoad = null
        }
    }

    private fun persistCdn(effect: SettingsEffectV2.SaveCdn) {
        scope.launch {
            networkSaveMutex.withLock {
                val result = try {
                    dependencies.saveCdnSettings(effect.settings)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    Result.failure(error)
                }
                result.fold(
                    onSuccess = {
                        dispatch(CdnEventV2.CdnSaveSucceeded(effect.revision, it))
                    },
                    onFailure = { error ->
                        dispatch(CdnEventV2.CdnSaveFailed(effect.revision, error.message))
                    },
                )
            }
        }
    }

    private fun runCdnProbe(effect: SettingsEffectV2.ProbeCdn) {
        cdnProbe?.cancel()
        cdnProbe = scope.launch {
            val result = try {
                dependencies.probeCdnHost(effect.url)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { outcome ->
                    val status = outcome.statusCode
                    if (status == null) {
                        dispatch(
                            CdnEventV2.CdnProbeFailed(effect.token, effect.url, outcome.message),
                        )
                    } else {
                        dispatch(
                            CdnEventV2.CdnProbeSucceeded(
                                token = effect.token,
                                url = effect.url,
                                statusCode = status,
                                latencyMillis = outcome.latencyMillis,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    dispatch(
                        CdnEventV2.CdnProbeFailed(
                            effect.token,
                            effect.url,
                            error.message ?: "测试失败",
                        ),
                    )
                },
            )
            cdnProbe = null
        }
    }

    private fun loadDohCache() {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            val result = runCatching { dependencies.dohCache() }
            result.fold(
                onSuccess = { entries ->
                    dispatch(
                        DiagnosticsEventV2.DohCacheLoaded(entries.getOrElse { emptyList() }),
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
            val result = runCatching { dependencies.clearDohCache() }
            result.fold(
                onSuccess = {
                    dispatch(
                        DiagnosticsEventV2.DiagnosticsNotice("DNS 缓存已清空"),
                    )
                    dispatch(DiagnosticsEventV2.DohCacheRequested)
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

    private fun copyText(text: String) {
        if (!dependencies.canCopyText) {
            dispatch(DiagnosticsEventV2.DiagnosticsNotice("当前宿主没有剪贴板"))
            return
        }
        dependencies.copyText(text)
        dispatch(DiagnosticsEventV2.DiagnosticsNotice("已复制到剪贴板"))
    }

    private fun refreshSource(effect: SettingsEffectV2.RefreshSource) {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            val result = runCatching { dependencies.refreshSource(effect.sourceId, effect.kind) }
            result.fold(
                onSuccess = { okay ->
                    dispatch(
                        DiagnosticsEventV2.DiagnosticsNotice(
                            if (okay.isSuccess) "已请求刷新 ${effect.sourceId}" else {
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

    private fun clearSourceDiagnostic(effect: SettingsEffectV2.ClearSourceDiagnostic) {
        diagnosticsWork?.cancel()
        diagnosticsWork = scope.launch {
            val result = runCatching { dependencies.clearSourceDiagnostic(effect.sourceId) }
            result.fold(
                onSuccess = { okay ->
                    dispatch(
                        DiagnosticsEventV2.DiagnosticsNotice(
                            if (okay.isSuccess) "已清除 ${effect.sourceId} 的诊断" else {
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
     * Runs at most one diagnostic at a time: a new request cancels the previous one,
     * so a slow resolver cannot deliver an answer for an endpoint the user has left.
     */
    private fun runDohTest(effect: SettingsEffectV2.TestDoh) {
        dohTest?.cancel()
        dohTest = scope.launch {
            val result = try {
                dependencies.testDoh(effect.provider, effect.customUrl)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { dispatch(SettingsEventV2.TestDohSucceeded(effect.token, it)) },
                onFailure = { error ->
                    dispatch(
                        SettingsEventV2.TestDohFailed(
                            token = effect.token,
                            message = error.message ?: "解析测试失败",
                        ),
                    )
                },
            )
            dohTest = null
        }
    }
}
