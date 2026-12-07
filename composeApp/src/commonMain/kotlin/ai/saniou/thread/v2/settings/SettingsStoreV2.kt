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
    private var requestLogObservation: Job? = null
    private var operationsObservation: Job? = null
    private var vpnObservation: Job? = null
    private var stopped = false
    private val saveMutex = Mutex()
    // Backup and storage run their own I/O (WebDAV, file dialogs, deletes) through
    // dedicated runners with their own mutexes; see SettingsBackupRunnerV2 and
    // SettingsStorageRunnerV2.
    private val backupRunner = SettingsBackupRunnerV2(dependencies, scope) { dispatch(it) }
    private val storageRunner = SettingsStorageRunnerV2(dependencies, scope) { dispatch(it) }
    // 诊断 + 实测排序/隧道检测 run through their own runner: the request log, DNS cache,
    // edge orders and adapter scan are four independent reads, so one slow resolver must not
    // cancel an adapter scan fired by the same screen.
    private val networkRunner = SettingsNetworkRunnerV2(dependencies, scope) { dispatch(it) }
    // 传输 + 图片来源: the network keys, the DoH/proxy diagnostics and the CDN view. It owns
    // the single save mutex for those two slices, so the store no longer needs one.
    private val transportRunner = SettingsNetworkTransportRunnerV2(dependencies, scope) { dispatch(it) }
    // 屏蔽规则 writes have their own mutex and runner: a rule write must not delay a
    // theme change, and its failure must not roll one back.
    private val blockRunner = SettingsBlockRunnerV2(dependencies, scope) { dispatch(it) }
    // 第三方服务: one serialized writer for the consent keys. It re-reads the stored state
    // after every answer, so the row shows what the transport gate will actually see.
    private val consentRunner = SettingsConsentRunnerV2(dependencies, scope) { dispatch(it) }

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
        dispatch(ConsentEventV2.ConsentRequested)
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
        // The VPN guard is refreshed on demand (before a measurement or from the row); this
        // only forwards the scans it already performed, so the row cannot show a stale tunnel.
        vpnObservation = scope.launch {
            dependencies.observeVpnGuard()
                .catch { }
                .collect { snapshot -> dispatch(EdgeEventV2.VpnStatusChanged(snapshot)) }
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
        transportRunner.stop()
        requestLogObservation?.cancel()
        requestLogObservation = null
        operationsObservation?.cancel()
        operationsObservation = null
        networkRunner.stop()
        consentRunner.stop()
        vpnObservation?.cancel()
        vpnObservation = null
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
            SettingsEffectV2.LoadNetwork,
            is SettingsEffectV2.SaveNetwork,
            is SettingsEffectV2.TestDoh,
            is SettingsEffectV2.TestProxy,
            SettingsEffectV2.LoadCdn,
            is SettingsEffectV2.SaveCdn,
            is SettingsEffectV2.ProbeCdn -> transportRunner.execute(effect)
            SettingsEffectV2.LoadDohCache,
            SettingsEffectV2.ClearDohCache,
            SettingsEffectV2.ClearRequestLog,
            SettingsEffectV2.LoadEdgeOrders,
            SettingsEffectV2.ClearEdgeOrders,
            SettingsEffectV2.RefreshVpnGuard,
            is SettingsEffectV2.CopyText,
            is SettingsEffectV2.RefreshSource,
            is SettingsEffectV2.ClearSourceDiagnostic -> networkRunner.execute(effect)
            is SettingsBackupEffectV2 -> backupRunner.execute(effect)
            is SettingsStorageEffectV2 -> storageRunner.execute(effect)
            SettingsEffectV2.LoadBlocks -> blockRunner.execute(effect)
            is SettingsEffectV2.BlockWrite -> blockRunner.execute(effect)
            SettingsEffectV2.LoadConsent,
            is SettingsEffectV2.SaveConsent -> consentRunner.execute(effect)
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

}
