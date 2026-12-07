package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.v2.EmptyInboxPortV2
import ai.saniou.thread.v2.EmptyLibraryPortV2
import ai.saniou.thread.v2.app.ThreadV2Source
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Enable/disable-able fake for the Settings port; records every write. */
class FakeSettingsDependenciesV2(
    initial: AppearancePreferences = AppearancePreferences(),
    private val sourceList: List<SourceSettingV2> = testSettingsSources,
    var saveResult: Result<Unit> = Result.success(Unit),
    var resetResult: Result<Unit> = Result.success(Unit),
    var sourcesFailure: Throwable? = null,
    initialNetwork: NetworkSettingsV2 = NetworkSettingsV2(),
    var networkLoadFailure: Throwable? = null,
    var networkLoadDelayMs: Long = 0L,
    var networkSaveResult: Result<Unit> = Result.success(Unit),
    var dohTestResult: Result<DohTestResult> = Result.success(testDohResult),
    initialBlocks: BlockRulesV2 = BlockRulesV2(),
    var blockWriteResult: Result<BlockRulesV2>? = null,
    initialCdn: CdnPayloadV2 = CdnPayloadV2(),
    var cdnSaveResult: Result<CdnPayloadV2>? = null,
    var cdnProbeResult: Result<CdnProbeOutcomeV2> = Result.success(
        CdnProbeOutcomeV2(statusCode = 200, latencyMillis = 35, message = "200"),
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
    initialStoragePrefs: StoragePreferencesV2 = StoragePreferencesV2(),
    initialExperimental: SettingsExperimentalPreferencesV2 = SettingsExperimentalPreferencesV2(),
    var experimentalSaveResult: Result<Unit> = Result.success(Unit),
    initialConsent: ConsentState = ConsentState(),
) : SettingsDependenciesV2 {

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
    val savedCdn: MutableList<CdnSettingsV2> = mutableListOf()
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
    val savedExperimental: MutableList<SettingsExperimentalPreferencesV2> = mutableListOf()

    override suspend fun loadExperimentalPreferences(): Result<SettingsExperimentalPreferencesV2> =
        Result.success(experimentalPrefs.value)

    override suspend fun saveExperimentalPreferences(
        preferences: SettingsExperimentalPreferencesV2,
    ): Result<Unit> {
        savedExperimental += preferences
        return experimentalSaveResult.onSuccess { experimentalPrefs.value = preferences }
    }

    /** Every storage-preference write; the clear-on-exit toggle must land here. */
    val savedStoragePrefs: MutableList<StoragePreferencesV2> = mutableListOf()
    var storagePrefsSaveResult: Result<Unit> = Result.success(Unit)

    override suspend fun loadStoragePreferences(): Result<StoragePreferencesV2> =
        Result.success(storagePrefs.value)

    override suspend fun saveStoragePreferences(prefs: StoragePreferencesV2): Result<Unit> {
        savedStoragePrefs += prefs
        return storagePrefsSaveResult.onSuccess { storagePrefs.value = prefs }
    }

    /** Every network write the store attempted, in call order. */
    val savedNetwork: MutableList<NetworkSettingsV2> = mutableListOf()

    /** Every diagnostic the store requested, so the endpoint passed through is visible. */
    val testedDoh: MutableList<Pair<NetworkDohProviderV2, String>> = mutableListOf()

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

    override fun sources(): List<SourceSettingV2> {
        sourcesFailure?.let { throw it }
        return sourceList
    }

    fun emit(preferences: AppearancePreferences) {
        this.preferences.value = preferences
    }

    override suspend fun loadNetworkSettings(): Result<NetworkSettingsV2> {
        if (networkLoadDelayMs > 0) delay(networkLoadDelayMs)
        networkLoadFailure?.let { return Result.failure(it) }
        return Result.success(network.value)
    }

    override suspend fun saveNetworkSettings(settings: NetworkSettingsV2): Result<Unit> {
        savedNetwork += settings
        return networkSaveResult.onSuccess { network.value = settings }
    }

    override suspend fun testDoh(
        provider: NetworkDohProviderV2,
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

    override suspend fun loadCdnSettings(): Result<CdnPayloadV2> = Result.success(cdn.value)

    override suspend fun saveCdnSettings(settings: CdnSettingsV2): Result<CdnPayloadV2> {
        savedCdn += settings
        val next = CdnPayloadV2(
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

    override suspend fun probeCdnHost(url: String): Result<CdnProbeOutcomeV2> {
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

    fun emitCdn(payload: CdnPayloadV2) {
        cdn.value = payload
    }

    override suspend fun blockRules(): Result<BlockRulesV2> = Result.success(blocks.value)

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): Result<BlockRulesV2> {
        addedKeywords += keywords to scope
        return blockWrite(blocks.value.copy(rules = blocks.value.rules + keywordRule(keywords, scope)))
    }

    override suspend fun addUserRule(
        userName: String,
        scope: ContentBlockScope,
    ): Result<BlockRulesV2> {
        addedUsers += userName to scope
        return blockWrite(blocks.value.copy(rules = blocks.value.rules + userRule(userName, scope)))
    }

    override suspend fun removeBlockRule(id: Long): Result<BlockRulesV2> {
        removedBlocks += id
        return blockWrite(blocks.value.copy(rules = blocks.value.rules.filterNot { it.id == id }))
    }

    override suspend fun saveBlockHideMode(mode: BlockHideMode): Result<BlockRulesV2> {
        savedHideModes += mode
        return blockWrite(blocks.value.copy(hideMode = mode))
    }

    private fun blockWrite(next: BlockRulesV2): Result<BlockRulesV2> =
        (blockWriteResult ?: Result.success(next)).onSuccess { blocks.value = it }

    override val canCopyText: Boolean get() = copyEnabled

    override fun copyText(text: String): Result<Unit> {
        copiedTexts += text
        return copyResult
    }

    override fun close() {
        closed = true
    }

    fun emitNetwork(settings: NetworkSettingsV2) {
        network.value = settings
    }

    /* ---- 第三方服务 (see SettingsConsentFakeV2) ---- */

    /** The consent slice; split out so this file stays under the line budget. */
    val consent = SettingsConsentFakeV2(initialConsent)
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
fun loadedNetworkState(settings: NetworkSettingsV2 = NetworkSettingsV2()): NetworkStateV2 =
    NetworkStateV2(
        settings = settings,
        lastSaved = settings,
        customUrlDraft = settings.customUrl,
        cdnBaseDraft = settings.imageCdnBase,
        proxyHostDraft = settings.proxyHost,
        proxyPortDraft = settings.proxyPort.takeIf { it > 0 }?.toString().orEmpty(),
        loaded = true,
    )

val testSettingsSources: List<SourceSettingV2> = listOf(
    SourceSettingV2(
        id = "tieba",
        name = "贴吧",
        capabilities = listOf("板块", "聚合", "搜索"),
    ),
    SourceSettingV2(
        id = "nmb",
        name = "A岛",
        capabilities = listOf("板块", "聚合", "回复"),
    ),
    SourceSettingV2(
        id = "discourse",
        name = "Linux.do",
        capabilities = listOf("板块", "聚合"),
    ),
)

/** Loaded state with explicit preferences, mirroring one real repository emission. */
fun loadedSettingsState(
    preferences: AppearancePreferences = AppearancePreferences(),
    theme: ThemeChoiceV2 = SettingsAppearanceMapperV2.themeChoice(preferences.themeMode),
): SettingsStateV2 = SettingsStateV2(
    preferences = preferences,
    themeSelection = theme,
    lastSaved = SettingsSnapshotV2(preferences, theme),
    loaded = true,
)

val DarkPreferences: AppearancePreferences = AppearancePreferences(themeMode = ThemeMode.DARK)

/* ------------------------------------------------------------------------- */
/* Real shell fixtures for Settings integration/screenshot tests             */
/* ------------------------------------------------------------------------- */

val settingsShellSources: List<ThreadV2Source> = listOf(
    ThreadV2Source("tieba", "贴吧", ThreadSourceV2.Tieba),
    ThreadV2Source("nmb", "A岛", ThreadSourceV2.Nmbxd),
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

object SettingsShellFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()
    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

object SettingsShellThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("not used by the Settings screens"))
}

val SettingsShellLibraryDependencies: LibraryDependenciesV2 = EmptyLibraryPortV2

val SettingsShellInboxDependencies: InboxDependenciesV2 = EmptyInboxPortV2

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
