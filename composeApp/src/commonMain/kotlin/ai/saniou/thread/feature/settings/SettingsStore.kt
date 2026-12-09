package ai.saniou.thread.feature.settings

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
 * Executes [SettingsEffect]s and owns Settings state.
 *
 * Observation starts once and stays alive for the holder's scope, so preferences
 * saved from the legacy settings surface are still applied while the app is open.
 * Persistence is serialized with a [Mutex]; revision checks live in the reducer.
 * Appearance and network saves use separate mutexes: a slow network write must not
 * delay a theme change, and the two slices roll back independently.
 *
 * [stop] cancels the observation, any in-flight diagnostic and closes the port's
 * adapter (the DoH HTTP client) so the store does not leak its socket pool.
 */
class SettingsStore(
    private val dependencies: SettingsDependencies,
    private val scope: CoroutineScope,
    initialState: SettingsState = SettingsState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SettingsState> = mutableState.asStateFlow()

    private var observation: Job? = null
    private var webDavObservation: Job? = null
    private var engineHealth: Job? = null
    private var requestLogObservation: Job? = null
    private var operationsObservation: Job? = null
    private var vpnObservation: Job? = null
    private var stopped = false
    private val saveMutex = Mutex()
    // Backup and storage run their own I/O (WebDAV, file dialogs, deletes) through
    // dedicated runners with their own mutexes; see SettingsBackupRunner and
    // SettingsStorageRunner.
    private val backupRunner = SettingsBackupRunner(dependencies, scope) { dispatch(it) }
    private val storageRunner = SettingsStorageRunner(dependencies, scope) { dispatch(it) }
    // 诊断 + 实测排序/隧道检测 run through their own runner: the request log, DNS cache,
    // edge orders and adapter scan are four independent reads, so one slow resolver must not
    // cancel an adapter scan fired by the same screen.
    private val networkRunner = SettingsNetworkRunner(dependencies, scope) { dispatch(it) }
    // 传输 + 图片来源: the network keys, the DoH/proxy diagnostics and the CDN view. It owns
    // the single save mutex for those two slices, so the store no longer needs one.
    private val transportRunner = SettingsNetworkTransportRunner(dependencies, scope) { dispatch(it) }
    // 屏蔽规则 writes have their own mutex and runner: a rule write must not delay a
    // theme change, and its failure must not roll one back.
    private val blockRunner = SettingsBlockRunner(dependencies, scope) { dispatch(it) }
    // 第三方服务: one serialized writer for the consent keys. It re-reads the stored state
    // after every answer, so the row shows what the transport gate will actually see.
    private val consentRunner = SettingsConsentRunner(dependencies, scope) { dispatch(it) }

    fun start() {
        if (observation != null) return
        observation = scope.launch {
            dependencies.observe()
                .catch { error ->
                    dispatch(
                        SettingsEvent.PreferencesFailed(
                            error.message ?: "读取外观设置失败",
                        ),
                    )
                }
                .collect { preferences ->
                    dispatch(SettingsEvent.PreferencesLoaded(preferences))
                }
        }
        dispatch(SettingsEvent.SourcesRequested)
        dispatch(SettingsEvent.NetworkRequested)
        dispatch(SettingsStorageEvent.StorageRequested)
        dispatch(SettingsStorageEvent.PreferencesRequested)
        dispatch(SettingsBlockEvent.BlocksRequested)
        dispatch(ConsentEvent.ConsentRequested)
        dispatch(
            SettingsBackupEvent.CapabilitiesObserved(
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
                        SettingsBackupEvent.ConfigObserveFailed(
                            error.message ?: "读取 WebDAV 配置失败",
                        ),
                    )
                }
                .collect { config ->
                    dispatch(SettingsBackupEvent.ConfigObserved(config))
                }
        }
        // Real resolver attempts from the shared engine policy; the page renders the
        // last provider/latency instead of inventing a "connected" state.
        engineHealth = scope.launch {
            dependencies.observeDohHealth().collect { snapshot ->
                dispatch(SettingsEvent.EngineHealthChanged(snapshot))
            }
        }
        // The request log is a process-wide ring buffer: collect it here so the diagnostics
        // list is the same log the transport writes, not a copy that can drift.
        requestLogObservation = scope.launch {
            dependencies.observeNetworkLog()
                .catch { emit(emptyList()) }
                .collect { entries -> dispatch(DiagnosticsEvent.NetworkLogChanged(entries)) }
        }
        operationsObservation = scope.launch {
            dependencies.observeOperations()
                .catch { emit(ai.saniou.thread.domain.model.operations.OperationsSnapshot()) }
                .collect { snapshot -> dispatch(DiagnosticsEvent.OperationsChanged(snapshot)) }
        }
        // The VPN guard is refreshed on demand (before a measurement or from the row); this
        // only forwards the scans it already performed, so the row cannot show a stale tunnel.
        vpnObservation = scope.launch {
            dependencies.observeVpnGuard()
                .catch { }
                .collect { snapshot -> dispatch(EdgeEvent.VpnStatusChanged(snapshot)) }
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

    fun dispatch(event: SettingsEvent) {
        if (stopped) return
        val reduction = SettingsReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SettingsEffect) {
        when (effect) {
            is SettingsEffect.Save -> persist(effect)
            is SettingsEffect.Reset -> reset(effect)
            SettingsEffect.LoadSources -> loadSources()
            SettingsEffect.LoadNetwork,
            is SettingsEffect.SaveNetwork,
            is SettingsEffect.TestDoh,
            is SettingsEffect.TestProxy,
            SettingsEffect.LoadCdn,
            is SettingsEffect.SaveCdn,
            is SettingsEffect.ProbeCdn -> transportRunner.execute(effect)
            SettingsEffect.LoadDohCache,
            SettingsEffect.ClearDohCache,
            SettingsEffect.ClearRequestLog,
            SettingsEffect.LoadEdgeOrders,
            SettingsEffect.ClearEdgeOrders,
            SettingsEffect.RefreshVpnGuard,
            is SettingsEffect.CopyText,
            is SettingsEffect.RefreshSource,
            is SettingsEffect.ClearSourceDiagnostic -> networkRunner.execute(effect)
            is SettingsBackupEffect -> backupRunner.execute(effect)
            is SettingsStorageEffect -> storageRunner.execute(effect)
            SettingsEffect.LoadBlocks -> blockRunner.execute(effect)
            is SettingsEffect.BlockWrite -> blockRunner.execute(effect)
            SettingsEffect.LoadConsent,
            is SettingsEffect.SaveConsent -> consentRunner.execute(effect)
        }
    }

    private fun persist(effect: SettingsEffect.Save) {
        scope.launch {
            saveMutex.withLock {
                val result = runCatching { dependencies.save(effect.preferences) }
                    .getOrElse { Result.failure(it) }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEvent.SaveSucceeded(
                                revision = effect.revision,
                                saved = SettingsSnapshot(
                                    effect.preferences,
                                    effect.themeSelection,
                                ),
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEvent.SaveFailed(
                                revision = effect.revision,
                                message = error.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun reset(effect: SettingsEffect.Reset) {
        scope.launch {
            saveMutex.withLock {
                val result = runCatching { dependencies.resetAll() }
                    .getOrElse { Result.failure(it) }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEvent.ResetSucceeded(
                                revision = effect.revision,
                                saved = SettingsSnapshot(
                                    effect.preferences,
                                    effect.themeSelection,
                                ),
                            ),
                        )
                        // The same reset wrote the network defaults; the slice must show
                        // them without claiming a separate "saved" banner.
                        dispatch(
                            SettingsEvent.NetworkResetApplied(NetworkSettings.Default),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEvent.ResetFailed(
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
            .onSuccess { dispatch(SettingsEvent.SourcesLoaded(it)) }
            .onFailure { error ->
                dispatch(
                    SettingsEvent.SourcesFailed(
                        error.message ?: "读取来源目录失败",
                    ),
                )
            }
    }

}
