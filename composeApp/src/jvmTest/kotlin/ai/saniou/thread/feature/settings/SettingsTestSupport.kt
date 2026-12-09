package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.theme.ThreadSource as DesignThreadSource
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.feature.EmptyInboxPort
import ai.saniou.thread.feature.EmptyLibraryPort
import ai.saniou.thread.feature.app.ThreadSource
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedPageData
import ai.saniou.thread.feature.feed.FeedQuery
import ai.saniou.thread.feature.feed.FeedSource
import ai.saniou.thread.feature.inbox.InboxDependencies
import ai.saniou.thread.feature.inbox.InboxItem
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.library.LibraryPageData
import ai.saniou.thread.feature.library.LibraryQuery
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.thread.ThreadPageData
import ai.saniou.thread.feature.thread.ThreadRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Enable/disable-able fake for the Settings port; records every write. */
class FakeSettingsDependencies(
    initial: AppearancePreferences = AppearancePreferences(),
    private val sourceList: List<SourceSetting> = testSettingsSources,
    var saveResult: Result<Unit> = Result.success(Unit),
    var resetResult: Result<Unit> = Result.success(Unit),
    var sourcesFailure: Throwable? = null,
    initialNetwork: NetworkSettings = NetworkSettings(),
    var networkLoadFailure: Throwable? = null,
    var networkLoadDelayMs: Long = 0L,
    var networkSaveResult: Result<Unit> = Result.success(Unit),
    var dohTestResult: Result<DohTestResult> = Result.success(testDohResult),
    initialBlocks: BlockRules = BlockRules(),
    var blockWriteResult: Result<BlockRules>? = null,
    initialCdn: CdnPayload = CdnPayload(),
    var cdnSaveResult: Result<CdnPayload>? = null,
    var cdnProbeResult: Result<CdnProbeOutcome> = Result.success(
        CdnProbeOutcome(statusCode = 200, latencyMillis = 35, message = "200"),
    ),
    var proxyProbeResult: Result<ai.saniou.thread.network.ProxyProbeResult> = Result.success(
        ai.saniou.thread.network.ProxyProbeResult(
            success = true,
            statusCode = 200,
            latencyMillis = 21,
            detail = "代理可用：200",
        ),
    ),
    initialLog: List<ai.saniou.thread.network.NetworkRequestLogEntry> = emptyList(),
    initialCache: List<ai.saniou.thread.network.doh.DohCacheEntry> = emptyList(),
    initialEdgeOrders: List<ai.saniou.thread.network.edge.EdgeOrderSnapshot> = emptyList(),
    initialVpn: ai.saniou.thread.network.vpn.VpnGuardSnapshot? = null,
    var edgeOrdersFailure: Throwable? = null,
    var vpnRefreshFailure: Throwable? = null,
    initialOperations: ai.saniou.thread.domain.model.operations.OperationsSnapshot =
        ai.saniou.thread.domain.model.operations.OperationsSnapshot(),
    initialStoragePrefs: StoragePreferences = StoragePreferences(),
    initialExperimental: SettingsExperimentalPreferences = SettingsExperimentalPreferences(),
    var experimentalSaveResult: Result<Unit> = Result.success(Unit),
    initialConsent: ConsentState = ConsentState(),
) : SettingsDependencies {

    private val preferences = MutableStateFlow(initial)
    private val network = MutableStateFlow(initialNetwork)
    private val blocks = MutableStateFlow(initialBlocks)
    private val cdn = MutableStateFlow(initialCdn)
    private val requestLog = MutableStateFlow(initialLog)
    private val dohCache = MutableStateFlow(initialCache)
    private val edgeOrders = MutableStateFlow(initialEdgeOrders)
    private val vpn = MutableStateFlow(initialVpn ?: ai.saniou.thread.network.vpn.VpnGuardSnapshot())
    private val operations = MutableStateFlow(initialOperations)
    private val storagePrefs = MutableStateFlow(initialStoragePrefs)
    private val experimentalPrefs = MutableStateFlow(initialExperimental)

    /** Every CDN write the port accepted, and every probe it ran. */
    val savedCdn: MutableList<CdnSettings> = mutableListOf()
    val probedCdn: MutableList<String> = mutableListOf()
    val probedProxies: MutableList<ai.saniou.thread.network.HttpProxyConfig> = mutableListOf()
    val retriedSources: MutableList<String> = mutableListOf()
    val clearedDiagnostics: MutableList<String> = mutableListOf()
    var clearedLogCount: Int = 0
        private set
    var clearedDohCacheCount: Int = 0
        private set
    var clearedEdgeOrdersCount: Int = 0
        private set
    var vpnRefreshCount: Int = 0
        private set
    /** Clipboard stand-in: the diagnostics copy action must land here. */
    var copyEnabled: Boolean = false

    /** A throwing/failed clipboard write must reach the page as a failure, not a copy. */
    var copyResult: Result<Unit> = Result.success(Unit)
    val copiedTexts: MutableList<String> = mutableListOf()

    /** Every block write the port accepted, so a smoke test can prove the affordance is wired. */
    val addedKeywords: MutableList<Pair<List<String>, ContentBlockScope>> = mutableListOf()
    val addedUsers: MutableList<Pair<String, ContentBlockScope>> = mutableListOf()
    val removedBlocks: MutableList<Long> = mutableListOf()
    val savedHideModes: MutableList<BlockHideMode> = mutableListOf()

    val saved: MutableList<AppearancePreferences> = mutableListOf()
    var resetCount: Int = 0
        private set

    /** Every experimental write (unlock + both flags) the port accepted. */
    val savedExperimental: MutableList<SettingsExperimentalPreferences> = mutableListOf()

    override suspend fun loadExperimentalPreferences(): Result<SettingsExperimentalPreferences> =
        Result.success(experimentalPrefs.value)

    override suspend fun saveExperimentalPreferences(
        preferences: SettingsExperimentalPreferences,
    ): Result<Unit> {
        savedExperimental += preferences
        return experimentalSaveResult.onSuccess { experimentalPrefs.value = preferences }
    }

    /** Every storage-preference write; the clear-on-exit toggle must land here. */
    val savedStoragePrefs: MutableList<StoragePreferences> = mutableListOf()
    var storagePrefsSaveResult: Result<Unit> = Result.success(Unit)

    override suspend fun loadStoragePreferences(): Result<StoragePreferences> =
        Result.success(storagePrefs.value)

    override suspend fun saveStoragePreferences(prefs: StoragePreferences): Result<Unit> {
        savedStoragePrefs += prefs
        return storagePrefsSaveResult.onSuccess { storagePrefs.value = prefs }
    }

    /** Every network write the store attempted, in call order. */
    val savedNetwork: MutableList<NetworkSettings> = mutableListOf()

    /** Every diagnostic the store requested, so the endpoint passed through is visible. */
    val testedDoh: MutableList<Pair<NetworkDohProvider, String>> = mutableListOf()

    var closed: Boolean = false
        private set

    override fun observe(): Flow<AppearancePreferences> = preferences

    override suspend fun save(preferences: AppearancePreferences): Result<Unit> {
        saved += preferences
        return saveResult.onSuccess { this.preferences.value = preferences }
    }

    override suspend fun reset(): Result<Unit> {
        resetCount += 1
        return resetResult.onSuccess {
            this.preferences.value = AppearancePreferences()
        }
    }

    override fun sources(): List<SourceSetting> {
        sourcesFailure?.let { throw it }
        return sourceList
    }

    fun emit(preferences: AppearancePreferences) {
        this.preferences.value = preferences
    }

    override suspend fun loadNetworkSettings(): Result<NetworkSettings> {
        if (networkLoadDelayMs > 0) delay(networkLoadDelayMs)
        networkLoadFailure?.let { return Result.failure(it) }
        return Result.success(network.value)
    }

    override suspend fun saveNetworkSettings(settings: NetworkSettings): Result<Unit> {
        savedNetwork += settings
        return networkSaveResult.onSuccess { network.value = settings }
    }

    override suspend fun testDoh(
        provider: NetworkDohProvider,
        customUrl: String,
    ): Result<DohTestResult> {
        testedDoh += provider to customUrl
        return dohTestResult
    }

    override suspend fun testProxy(
        proxy: ai.saniou.thread.network.HttpProxyConfig,
    ): Result<ai.saniou.thread.network.ProxyProbeResult> {
        probedProxies += proxy
        return proxyProbeResult
    }

    override suspend fun loadCdnSettings(): Result<CdnPayload> = Result.success(cdn.value)

    override suspend fun saveCdnSettings(settings: CdnSettings): Result<CdnPayload> {
        savedCdn += settings
        val next = CdnPayload(
            directory = cdn.value.directory.copy(
                currentBase = settings.overrideBase.ifBlank {
                    if (settings.mirrorsConsented) {
                        cdn.value.directory.hosts.maxByOrNull { it.weight }?.url
                            ?: cdn.value.directory.officialBase
                    } else {
                        cdn.value.directory.officialBase
                    }
                },
            ),
            settings = settings,
        )
        return (cdnSaveResult ?: Result.success(next)).onSuccess { cdn.value = it }
    }

    override suspend fun probeCdnHost(url: String): Result<CdnProbeOutcome> {
        probedCdn += url
        return cdnProbeResult
    }

    override fun observeNetworkLog(): Flow<List<ai.saniou.thread.network.NetworkRequestLogEntry>> =
        requestLog

    override fun clearNetworkLog() {
        clearedLogCount += 1
        requestLog.value = emptyList()
    }

    override suspend fun dohCache(): Result<List<ai.saniou.thread.network.doh.DohCacheEntry>> =
        Result.success(dohCache.value)

    override suspend fun clearDohCache(): Result<Unit> {
        clearedDohCacheCount += 1
        dohCache.value = emptyList()
        return Result.success(Unit)
    }

    override suspend fun edgeOrders(): Result<List<ai.saniou.thread.network.edge.EdgeOrderSnapshot>> {
        edgeOrdersFailure?.let { return Result.failure(it) }
        return Result.success(edgeOrders.value)
    }

    override suspend fun clearEdgeOrders(): Result<Unit> {
        clearedEdgeOrdersCount += 1
        edgeOrders.value = emptyList()
        return Result.success(Unit)
    }

    override fun observeVpnGuard(): Flow<ai.saniou.thread.network.vpn.VpnGuardSnapshot> = vpn

    override suspend fun refreshVpnGuard(): Result<ai.saniou.thread.network.vpn.VpnGuardSnapshot> {
        vpnRefreshCount += 1
        vpnRefreshFailure?.let { return Result.failure(it) }
        return Result.success(vpn.value)
    }

    fun emitEdgeOrders(orders: List<ai.saniou.thread.network.edge.EdgeOrderSnapshot>) {
        edgeOrders.value = orders
    }

    fun emitVpn(snapshot: ai.saniou.thread.network.vpn.VpnGuardSnapshot) {
        vpn.value = snapshot
    }

    override fun observeOperations(): Flow<ai.saniou.thread.domain.model.operations.OperationsSnapshot> =
        operations

    override suspend fun refreshSource(
        sourceId: String,
        kind: ai.saniou.thread.domain.model.operations.ContentSourceKind,
    ): Result<Unit> {
        retriedSources += sourceId
        return Result.success(Unit)
    }

    override suspend fun clearSourceDiagnostic(sourceId: String): Result<Unit> {
        clearedDiagnostics += sourceId
        return Result.success(Unit)
    }

    fun emitLog(entries: List<ai.saniou.thread.network.NetworkRequestLogEntry>) {
        requestLog.value = entries
    }

    fun emitOperations(snapshot: ai.saniou.thread.domain.model.operations.OperationsSnapshot) {
        operations.value = snapshot
    }

    fun emitCdn(payload: CdnPayload) {
        cdn.value = payload
    }

    override suspend fun blockRules(): Result<BlockRules> = Result.success(blocks.value)

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): Result<BlockRules> {
        addedKeywords += keywords to scope
        return blockWrite(blocks.value.copy(rules = blocks.value.rules + keywordRule(keywords, scope)))
    }

    override suspend fun addUserRule(
        userName: String,
        scope: ContentBlockScope,
    ): Result<BlockRules> {
        addedUsers += userName to scope
        return blockWrite(blocks.value.copy(rules = blocks.value.rules + userRule(userName, scope)))
    }

    override suspend fun removeBlockRule(id: Long): Result<BlockRules> {
        removedBlocks += id
        return blockWrite(blocks.value.copy(rules = blocks.value.rules.filterNot { it.id == id }))
    }

    override suspend fun saveBlockHideMode(mode: BlockHideMode): Result<BlockRules> {
        savedHideModes += mode
        return blockWrite(blocks.value.copy(hideMode = mode))
    }

    private fun blockWrite(next: BlockRules): Result<BlockRules> =
        (blockWriteResult ?: Result.success(next)).onSuccess { blocks.value = it }

    override val canCopyText: Boolean get() = copyEnabled

    override fun copyText(text: String): Result<Unit> {
        copiedTexts += text
        return copyResult
    }

    override fun close() {
        closed = true
    }

    fun emitNetwork(settings: NetworkSettings) {
        network.value = settings
    }

    /* ---- 第三方服务 (see SettingsConsentFake) ---- */

    /** The consent slice; split out so this file stays under the line budget. */
    val consent = SettingsConsentFake(initialConsent)
    override suspend fun consentState(): Result<ConsentState> = consent.read()
    override suspend fun answerConsent(services: List<ThirdPartyService>, consented: Boolean) =
        consent.answer(services, consented)
}

val testDohResult: DohTestResult = DohTestResult(
    providerLabel = "Cloudflare",
    hostname = DOH_TEST_HOSTNAME,
    addresses = listOf("104.21.16.1", "172.67.160.1"),
    latencyMillis = 42,
)

/** Network slice already loaded from the port; drafts mirror the persisted values. */
fun loadedNetworkState(settings: NetworkSettings = NetworkSettings()): NetworkState =
    NetworkState(
        settings = settings,
        lastSaved = settings,
        customUrlDraft = settings.customUrl,
        cdnBaseDraft = settings.imageCdnBase,
        proxyHostDraft = settings.proxyHost,
        proxyPortDraft = settings.proxyPort.takeIf { it > 0 }?.toString().orEmpty(),
        loaded = true,
    )

val testSettingsSources: List<SourceSetting> = listOf(
    SourceSetting(
        id = "tieba",
        name = "贴吧",
        capabilities = listOf("板块", "聚合", "搜索"),
    ),
    SourceSetting(
        id = "nmb",
        name = "A岛",
        capabilities = listOf("板块", "聚合", "回复"),
    ),
    SourceSetting(
        id = "discourse",
        name = "Linux.do",
        capabilities = listOf("板块", "聚合"),
    ),
)

/** Loaded state with explicit preferences, mirroring one real repository emission. */
fun loadedSettingsState(
    preferences: AppearancePreferences = AppearancePreferences(),
    theme: ThemeChoice = SettingsAppearanceMapper.themeChoice(preferences.themeMode),
): SettingsState = SettingsState(
    preferences = preferences,
    themeSelection = theme,
    lastSaved = SettingsSnapshot(preferences, theme),
    loaded = true,
)

val DarkPreferences: AppearancePreferences = AppearancePreferences(themeMode = ThemeMode.DARK)

/* ------------------------------------------------------------------------- */
/* Real shell fixtures for Settings integration/screenshot tests             */
/* ------------------------------------------------------------------------- */

val settingsShellSources: List<ThreadSource> = listOf(
    ThreadSource("tieba", "贴吧", DesignThreadSource.Tieba),
    ThreadSource("nmb", "A岛", DesignThreadSource.Nmbxd),
)

fun settingsShellNavState(): WorkbenchNavState = WorkbenchNavState(
    destination = WorkbenchDestination.Home,
    sourceId = "tieba",
    stacks = WorkbenchNavState.defaultStacks() +
        (WorkbenchDestination.Home to listOf(
            WorkbenchRoutes.root(WorkbenchDestination.Home),
            WorkbenchRoutes.settings,
        )),
)

object SettingsShellFeedDependencies : FeedDependencies {
    override suspend fun sources(): List<FeedSource> = emptyList()
    override suspend fun load(query: FeedQuery): Result<FeedPageData> =
        Result.success(FeedPageData(items = emptyList()))
}

object SettingsShellThreadDependencies : ThreadDependencies {
    override suspend fun loadThread(request: ThreadRequest): Result<ThreadPageData> =
        Result.failure(UnsupportedOperationException("not used by the Settings screens"))
}

val SettingsShellLibraryDependencies: LibraryDependencies = EmptyLibraryPort

val SettingsShellInboxDependencies: InboxDependencies = EmptyInboxPort

private fun keywordRule(keywords: List<String>, scope: ContentBlockScope): ContentBlock =
    ContentBlock(
        id = 100L + keywords.size,
        type = ContentBlockType.KEYWORD,
        keywords = keywords,
        scope = scope,
    )

private fun userRule(userName: String, scope: ContentBlockScope): ContentBlock =
    ContentBlock(
        id = 200L + userName.length,
        type = ContentBlockType.USER,
        userName = userName,
        scope = scope,
    )
