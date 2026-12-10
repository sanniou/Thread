package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.components.platform.ThreadStoragePort
import ai.saniou.coreui.components.platform.ThreadStorageSnapshot
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.ConsentRepository
import ai.saniou.thread.feature.settings.BlockRules
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.ContentBlockPreferencesRepository
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockPreferences
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.network.NetworkRequestLogEntry
import ai.saniou.thread.network.doh.DohCacheEntry
import ai.saniou.thread.network.doh.DohHealthSnapshot
import ai.saniou.thread.feature.settings.platformSettingsFileService
import ai.saniou.thread.feature.settings.platformThreadStoragePort
import ai.saniou.thread.feature.settings.CdnPayload
import ai.saniou.thread.feature.settings.CdnProbeOutcome
import ai.saniou.thread.feature.settings.CdnSettings
import ai.saniou.thread.feature.settings.DohTestResult
import ai.saniou.thread.feature.settings.NetworkDohProvider
import ai.saniou.thread.feature.settings.NetworkSettings
import ai.saniou.thread.feature.settings.SettingsDependencies
import ai.saniou.thread.feature.settings.SourceSetting
import ai.saniou.thread.feature.settings.SettingsExperimentalPreferences
import ai.saniou.thread.feature.settings.StoragePreferences
import ai.saniou.thread.feature.settings.SettingsThemeChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach

/**
 * Production Settings port: appearance goes to `AppearanceRepository`, source
 * rows come from the live `SourceRepository` catalog, and the network slice is
 * delegated to [DomainNetworkSettings] (`SettingsRepository` + real DoH resolver).
 *
 * `SourceRepository.observeAvailableSources()` only exposes **enabled** sources,
 * so every row here is enabled and no disabled source is fabricated. Listing
 * disabled sources would require `SourceCatalog.descriptors`, which is outside
 * this port's contract.
 *
 * [networkSettings] is optional only so previews/tests can build the appearance +
 * sources port alone; the app root always supplies it. Without it the network
 * section honestly reports that saving/testing is not wired instead of faking a
 * success.
 *
 * The backup/storage members follow the same rule: every one delegates to a real
 * repository or platform port, and a `null` dependency turns into an explicit
 * "…未接线" failure rather than a success the app cannot back up. [storage] and
 * [fileService] default to the platform factories, so the desktop build gets the real
 * paths and AWT dialog without the app root having to pass anything.
 */
class DomainSettingsDependencies(
    private val appearanceRepository: AppearanceRepository,
    private val sourceRepository: SourceRepository,
    private val networkSettings: DomainNetworkSettings? = null,
    private val cdnSettings: DomainCdnSettings? = null,
    private val networkDiagnostics: DomainNetworkDiagnostics? = null,
    private val syncRepository: SyncRepository? = null,
    private val historyRepository: HistoryRepository? = null,
    private val draftRepository: PostDraftRepository? = null,
    private val storage: ThreadStoragePort? = platformThreadStoragePort(),
    private val fileService: UserDataFileService? = platformSettingsFileService(),
    private val onCopyText: ((String) -> Unit)? = null,
    private val contentBlockRepository: ContentBlockRepository? = null,
    private val contentBlockPreferencesRepository: ContentBlockPreferencesRepository? = null,
    /** Raw settings keys: only the storage preferences use it today. */
    private val settingsRepository: SettingsRepository? = null,
    /**
     * 第三方服务 consent; the very repository the transport gate consults.
     *
     * Optional only so previews/tests can build the appearance port alone; without it the
     * section honestly reports that consent is not wired instead of showing an empty list.
     */
    private val consentRepository: ConsentRepository? = null,
) : SettingsDependencies {

    /**
     * Every emission also (re)installs the font family and accent hue into the
     * theme channel, so surface-level appearance options paint without the root
     * forwarding extra parameters. The repository stays the single source of truth.
     */
    override fun observe(): Flow<AppearancePreferences> =
        appearanceRepository.observe().onEach { preferences ->
            SettingsThemeChannel.install(preferences)
        }

    override suspend fun save(preferences: AppearancePreferences): Result<Unit> =
        runCatching { appearanceRepository.save(preferences) }

    override suspend fun reset(): Result<Unit> =
        runCatching { appearanceRepository.reset() }

    /**
     * Network transport first, appearance second: if the network write fails the
     * appearance preference is untouched, so the failure is a clean no-op for the
     * user instead of a half-applied reset. Content (sources, accounts, favourites,
     * history, drafts, block rules, WebDAV credentials) is never touched.
     */
    override suspend fun resetAll(): Result<Unit> {
        if (networkSettings != null) {
            val network = saveNetworkSettings(NetworkSettings.Default)
            network.exceptionOrNull()?.let { error ->
                return Result.failure(
                    IllegalStateException("网络设置未重置：${error.message ?: "未知错误"}"),
                )
            }
        }
        return reset()
    }

    override suspend fun blockRules(): Result<BlockRules> {
        val blocks = contentBlockRepository
            ?: return Result.failure(IllegalStateException("屏蔽规则尚未接线"))
        val hideMode = contentBlockPreferencesRepository
            ?.observe()
            ?.first()
            ?.hideMode
            ?: BlockHideMode.TIP
        return runCatching { BlockRules(blocks.getBlocks(), hideMode) }
    }

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): Result<BlockRules> = writeRules { it.addKeywordRule(keywords, scope) }

    override suspend fun addUserRule(
        userName: String,
        scope: ContentBlockScope,
    ): Result<BlockRules> = writeRules { it.addUserRule(userId = null, userName = userName, scope = scope) }

    override suspend fun removeBlockRule(id: Long): Result<BlockRules> = writeRules { it.removeBlock(id) }

    override suspend fun saveBlockHideMode(mode: BlockHideMode): Result<BlockRules> {
        val preferences = contentBlockPreferencesRepository
            ?: return Result.failure(IllegalStateException("屏蔽显示方式尚未接线"))
        return runCatching {
            preferences.save(ContentBlockPreferences(hideMode = mode))
            blockRules().getOrThrow()
        }
    }

    /** Every rule write answers with the reloaded list, so the settings page never guesses. */
    private suspend fun writeRules(write: suspend (ContentBlockRepository) -> Unit): Result<BlockRules> {
        val blocks = contentBlockRepository
            ?: return Result.failure(IllegalStateException("屏蔽规则尚未接线"))
        return runCatching {
            write(blocks)
            blockRules().getOrThrow()
        }
    }

    override fun sources(): List<SourceSetting> =
        sourceRepository.getAvailableSources()
            .distinctBy { it.id }
            .map { source -> source.toSourceSetting() }

    override fun observeDohHealth(): Flow<DohHealthSnapshot> =
        networkSettings?.observeDohHealth() ?: emptyFlow()

    override suspend fun loadNetworkSettings(): Result<NetworkSettings> =
        networkSettings?.load() ?: Result.success(NetworkSettings.Default)

    override suspend fun saveNetworkSettings(settings: NetworkSettings): Result<Unit> =
        networkSettings?.save(settings)
            ?: Result.failure(IllegalStateException("网络设置尚未接线"))

    override suspend fun testDoh(
        provider: NetworkDohProvider,
        customUrl: String,
    ): Result<DohTestResult> = networkSettings?.testDoh(provider, customUrl)
        ?: Result.failure(IllegalStateException("DoH 诊断尚未接线"))

    override suspend fun testProxy(
        proxy: ai.saniou.thread.network.HttpProxyConfig,
    ): Result<ai.saniou.thread.network.ProxyProbeResult> = networkSettings?.testProxy(proxy)
        ?: Result.failure(IllegalStateException("代理测试尚未接线"))

    override suspend fun loadCdnSettings(): Result<CdnPayload> =
        cdnSettings?.load() ?: Result.failure(IllegalStateException("图片来源尚未接线"))

    override suspend fun saveCdnSettings(settings: CdnSettings): Result<CdnPayload> =
        cdnSettings?.save(settings) ?: Result.failure(IllegalStateException("图片来源尚未接线"))

    override suspend fun probeCdnHost(url: String): Result<CdnProbeOutcome> =
        cdnSettings?.probe(url) ?: Result.failure(IllegalStateException("图片来源尚未接线"))

    override fun observeNetworkLog(): Flow<List<NetworkRequestLogEntry>> =
        networkDiagnostics?.observeLog() ?: emptyFlow()

    override fun clearNetworkLog() {
        networkDiagnostics?.clearLog()
    }

    override suspend fun dohCache(): Result<List<DohCacheEntry>> =
        networkDiagnostics?.dohCache() ?: Result.failure(IllegalStateException("DNS 缓存尚未接线"))

    override suspend fun clearDohCache(): Result<Unit> =
        networkDiagnostics?.clearDohCache() ?: Result.failure(IllegalStateException("DNS 缓存尚未接线"))

    override suspend fun edgeOrders(): Result<List<ai.saniou.thread.network.edge.EdgeOrderSnapshot>> =
        networkDiagnostics?.edgeOrders()
            ?: Result.failure(IllegalStateException("实测排序尚未接线"))

    override suspend fun clearEdgeOrders(): Result<Unit> =
        networkDiagnostics?.clearEdgeOrders()
            ?: Result.failure(IllegalStateException("实测排序尚未接线"))

    override fun observeVpnGuard(): Flow<ai.saniou.thread.network.vpn.VpnGuardSnapshot> =
        networkDiagnostics?.observeVpnGuard() ?: emptyFlow()

    override suspend fun refreshVpnGuard(): Result<ai.saniou.thread.network.vpn.VpnGuardSnapshot> =
        networkDiagnostics?.refreshVpnGuard()
            ?: Result.failure(IllegalStateException("VPN 检测尚未接线"))

    override fun observeOperations(): Flow<OperationsSnapshot> =
        networkDiagnostics?.observeOperations() ?: emptyFlow()

    override suspend fun refreshSource(
        sourceId: String,
        kind: ContentSourceKind,
    ): Result<Unit> = networkDiagnostics?.refreshSource(sourceId, kind)
        ?: Result.failure(IllegalStateException("来源刷新尚未接线"))

    override suspend fun clearSourceDiagnostic(sourceId: String): Result<Unit> =
        networkDiagnostics?.clearSourceDiagnostic(sourceId)
            ?: Result.failure(IllegalStateException("来源诊断尚未接线"))

    override suspend fun exportUserData(): Result<UserDataExport> = syncPort { it.exportUserData() }

    override suspend fun importUserData(payload: String): Result<UserDataImportReport> =
        syncPort { it.importUserData(payload) }

    override fun observeWebDavConfig(): Flow<WebDavConfig?> =
        syncRepository?.observeWebDavConfig() ?: emptyFlow()

    override suspend fun saveWebDavConfig(config: WebDavConfig?): Result<Unit> =
        // SyncRepository returns Unit; the Result wrapper is this port's contract.
        syncPort { runCatching { it.saveWebDavConfig(config) } }

    override suspend fun backupToWebDav(force: Boolean): Result<UserDataExport> =
        syncPort { it.backupToWebDav(force) }

    override suspend fun restoreFromWebDav(): Result<UserDataImportReport> =
        syncPort { it.restoreFromWebDav() }

    override val canSaveExportFile: Boolean get() = fileService != null

    override suspend fun saveExportFile(fileName: String, payload: String): Result<String> =
        fileService?.exportText(fileName, payload)
            ?: Result.failure(IllegalStateException("当前宿主没有保存文件的入口"))

    override val canReadImportFile: Boolean get() = fileService != null

    override suspend fun readImportFile(): Result<String> =
        fileService?.importText()
            ?: Result.failure(IllegalStateException("当前宿主没有读取文件的入口"))

    // A throwing or missing clipboard is a reported failure; `canCopyText` stays only as
    // the capability flag the page uses to enable the button.
    override fun copyText(text: String): Result<Unit> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("没有可复制的内容"))
        val copy = onCopyText
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(text) }
    }

    override val canCopyText: Boolean get() = onCopyText != null

    override suspend fun storageSnapshot(): Result<ThreadStorageSnapshot> {
        val port = storage ?: return Result.failure(IllegalStateException("存储读取未接线"))
        return runCatching { port.snapshot() }
    }

    override suspend fun clearImageCache(): Result<Long> {
        val port = storage ?: return Result.failure(IllegalStateException("存储清理未接线"))
        return runCatching { port.clearImageCache() }
    }

    override suspend fun clearHistory(): Result<Unit> {
        val history = historyRepository
            ?: return Result.failure(IllegalStateException("历史未接线"))
        return runCatching { history.clearHistory() }
    }

    override suspend fun clearDrafts(): Result<Int> {
        val drafts = draftRepository
            ?: return Result.failure(IllegalStateException("草稿未接线"))
        // The draft store has no bulk delete; discarding every observed key is a real
        // delete and reports how many rows actually went away.
        return runCatching {
            val keys = drafts.observeAll().first().map { it.key }
            keys.forEach { key -> drafts.discard(key) }
            keys.size
        }
    }

    override suspend fun loadStoragePreferences(): Result<StoragePreferences> {
        val repository = settingsRepository
            ?: return Result.failure(IllegalStateException("存储偏好未接线"))
        return runCatching {
            val enabled = repository.getValue<Boolean>(StoragePreferences.CLEAR_ON_EXIT_KEY)
                ?: false
            StoragePreferences(clearImageCacheOnExit = enabled)
        }
    }

    override suspend fun saveStoragePreferences(prefs: StoragePreferences): Result<Unit> {
        val repository = settingsRepository
            ?: return Result.failure(IllegalStateException("存储偏好未接线"))
        return runCatching {
            repository.saveValue(StoragePreferences.CLEAR_ON_EXIT_KEY, prefs.clearImageCacheOnExit)
        }
    }

    override suspend fun loadExperimentalPreferences(): Result<SettingsExperimentalPreferences> {
        val repository = settingsRepository
            ?: return Result.failure(IllegalStateException("实验性设置未接线"))
        return runCatching {
            SettingsExperimentalPreferences(
                unlocked = repository.getValue<Boolean>(
                    SettingsExperimentalPreferences.UNLOCKED_KEY,
                ) ?: false,
                forceSplitIndex = repository.getValue<Boolean>(
                    SettingsExperimentalPreferences.FORCE_SPLIT_KEY,
                ) ?: false,
                verboseFeedback = repository.getValue<Boolean>(
                    SettingsExperimentalPreferences.VERBOSE_FEEDBACK_KEY,
                ) ?: false,
            )
        }
    }

    override suspend fun saveExperimentalPreferences(
        preferences: SettingsExperimentalPreferences,
    ): Result<Unit> {
        val repository = settingsRepository
            ?: return Result.failure(IllegalStateException("实验性设置未接线"))
        return runCatching {
            repository.saveValue(
                SettingsExperimentalPreferences.UNLOCKED_KEY,
                preferences.unlocked,
            )
            repository.saveValue(
                SettingsExperimentalPreferences.FORCE_SPLIT_KEY,
                preferences.forceSplitIndex,
            )
            repository.saveValue(
                SettingsExperimentalPreferences.VERBOSE_FEEDBACK_KEY,
                preferences.verboseFeedback,
            )
        }
    }

    override fun close() {
        networkSettings?.close()
        cdnSettings?.close()
    }

    /* --------------------------------------------------------------------- */
    /* 第三方服务 (consent)                                                   */
    /* --------------------------------------------------------------------- */

    /**
     * The same repository the transport gate reads.
     *
     * `null` is a real answer for a graph without consent wiring, but not a *success*: the
     * section then says 第三方服务未接线 instead of showing an empty list that would read as
     * "nothing to decide".
     */
    override suspend fun consentState(): Result<ConsentState> {
        val repository = consentRepository
            ?: return Result.failure(IllegalStateException("第三方服务未接线"))
        return runCatching { repository.current() }
    }

    /**
     * Records the answer for exactly these services.
     *
     * `ConsentRepository.answer` already implements revoke-as-removal: a declined id leaves the
     * consented set, so the transport gate refuses its hosts on the next request.
     */
    override suspend fun answerConsent(
        services: List<ThirdPartyService>,
        consented: Boolean,
    ): Result<Unit> {
        val repository = consentRepository
            ?: return Result.failure(IllegalStateException("第三方服务未接线"))
        if (services.isEmpty()) return Result.success(Unit)
        return runCatching { repository.answer(services, consented) }
    }

    private suspend fun <T> syncPort(
        block: suspend (SyncRepository) -> Result<T>,
    ): Result<T> {
        val sync = syncRepository
            ?: return Result.failure(IllegalStateException("备份未接线"))
        return try {
            block(sync)
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }
}

internal fun Source.toSourceSetting(): SourceSetting = SourceSetting(
    id = id,
    name = name,
    // SourceRepository only exposes the enabled runtime catalog.
    enabled = true,
    capabilities = sourceCapabilityLabels(capabilities),
)

/** Only capabilities the connector actually declares; no implied feature labels. */
internal fun sourceCapabilityLabels(capabilities: SourceCapabilities): List<String> =
    buildList {
        if (capabilities.supportsChannelCatalog) add("板块")
        if (capabilities.supportsFeedAggregation) add("聚合")
        if (capabilities.supportsSearch) add("搜索")
        if (capabilities.supportsTopicCreation) add("发帖")
        if (capabilities.supportsReplies) add("回复")
        if (capabilities.supportsAttachments) add("附件")
        if (capabilities.supportsLogin) add("登录")
    }
