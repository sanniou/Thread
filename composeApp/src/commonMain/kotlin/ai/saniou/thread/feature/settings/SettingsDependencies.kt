package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.platform.ThreadStorageSnapshot
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.network.NetworkRequestLogEntry
import ai.saniou.thread.network.ProxyProbeResult
import ai.saniou.thread.network.doh.DohCacheEntry
import ai.saniou.thread.network.doh.DohHealthSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The narrow port the Settings page needs.
 *
 * The production adapter ([ai.saniou.thread.feature.wiring.DomainSettingsDependencies])
 * delegates to `AppearanceRepository`, `SourceRepository` and — for the network
 * slice — `SettingsRepository` plus a real `JsonDohResolver`; tests and previews
 * supply fakes. `save`/`reset`/`saveNetworkSettings` return [Result] so the page can
 * roll back an optimistic change instead of pretending it persisted.
 *
 * The network methods are separate from the appearance ones because they have
 * different lifecycles: appearance is one domain object with a live observation,
 * while network values are independent keys that are only read on demand.
 */
interface SettingsDependencies {
    fun observe(): Flow<AppearancePreferences>

    suspend fun save(preferences: AppearancePreferences): Result<Unit>

    suspend fun reset(): Result<Unit>

    /**
     * App-config reset: appearance/reading **and** the network transport keys (DoH,
     * proxy, CDN base, timeouts, rate limits), while accounts, sources, favourites,
     * history, drafts, block rules and the WebDAV credentials are kept.
     * The default only resets appearance so fakes stay simple; the production adapter
     * overrides it. A failure names the step that failed instead of claiming success.
     */
    suspend fun resetAll(): Result<Unit> = reset()

    /** Enabled source catalog in catalog order; never a fabricated list. */
    fun sources(): List<SourceSetting>

    /**
     * Reads the persisted network keys (DoH, CDN and proxy). Values that are absent or unreadable
     * fall back to [NetworkSettings.Default] rather than failing the whole page.
     */
    suspend fun loadNetworkSettings(): Result<NetworkSettings>

    /** Writes the network keys; all-or-nothing from the page's point of view. */
    suspend fun saveNetworkSettings(settings: NetworkSettings): Result<Unit>

    /**
     * Real engine resolution attempts recorded by the shared [ai.saniou.thread.network.doh.DohHealthStore]:
     * last provider, latency and per-provider health. `emptyFlow` for fakes/previews so
     * the page simply has no engine line rather than a fabricated one.
     */
    fun observeDohHealth(): Flow<DohHealthSnapshot> = emptyFlow()

    /**
     * Resolves [DOH_TEST_HOSTNAME]'s A record through [provider] and reports the
     * addresses with the measured round-trip. [customUrl] is used only when
     * [provider] is [NetworkDohProvider.Custom]; [NetworkDohProvider.Off] fails.
     */
    suspend fun testDoh(
        provider: NetworkDohProvider,
        customUrl: String,
    ): Result<DohTestResult>

    /**
     * Sends one real request through [proxy] and reports what happened. The candidate comes
     * from the fields on screen, not from the stored setting, so a proxy can be verified
     * before it is saved. `null` platform probe (iOS/browser) is a failure with a reason.
     */
    suspend fun testProxy(proxy: ai.saniou.thread.network.HttpProxyConfig): Result<ProxyProbeResult> =
        Result.failure(IllegalStateException("当前平台无法通过候选代理发请求"))

    /* --------------------------------------------------------------------- */
    /* 图片来源 (CDN)                                                        */
    /* --------------------------------------------------------------------- */

    /**
     * Real per-source CDN view: the NMB mirror list the API published, the host actually in
     * use and the consent triple. Fails when the source list cannot be read, so the section
     * can say 未接线 instead of showing an empty (and misleading) list.
     */
    suspend fun loadCdnSettings(): Result<CdnPayload> =
        Result.failure(IllegalStateException("图片来源未接线"))

    /** Persists consent/pin and re-applies it to the image loader; answers the new view. */
    suspend fun saveCdnSettings(settings: CdnSettings): Result<CdnPayload> =
        Result.failure(IllegalStateException("图片来源未接线"))

    /** Fetches the selected host once and reports the real status/latency. */
    suspend fun probeCdnHost(url: String): Result<CdnProbeOutcome> =
        Result.failure(IllegalStateException("图片来源未接线"))

    /* --------------------------------------------------------------------- */
    /* 网络诊断                                                              */
    /* --------------------------------------------------------------------- */

    /** Bounded, redacted request log written by the transport plugin. */
    fun observeNetworkLog(): Flow<List<NetworkRequestLogEntry>> = emptyFlow()

    fun clearNetworkLog() {}

    /** Live DoH cache of the resolver the engine actually uses. */
    suspend fun dohCache(): Result<List<DohCacheEntry>> =
        Result.failure(IllegalStateException("DNS 缓存未接线"))

    suspend fun clearDohCache(): Result<Unit> =
        Result.failure(IllegalStateException("DNS 缓存未接线"))

    /**
     * Measured orders the engine currently holds (`network.edgeSelect`). Empty is a real
     * answer: nothing has been measured yet, or this target cannot race addresses.
     */
    suspend fun edgeOrders(): Result<List<ai.saniou.thread.network.edge.EdgeOrderSnapshot>> =
        Result.success(emptyList())

    /** Drops the measured orders so the next resolution measures again. */
    suspend fun clearEdgeOrders(): Result<Unit> = Result.success(Unit)

    /** Last adapter scan (`network.vpnGuard`); `emptyFlow` when the platform cannot enumerate. */
    fun observeVpnGuard(): Flow<ai.saniou.thread.network.vpn.VpnGuardSnapshot> = emptyFlow()

    /** Runs one adapter scan now; fails with a reason when the platform has no detector. */
    suspend fun refreshVpnGuard(): Result<ai.saniou.thread.network.vpn.VpnGuardSnapshot> =
        Result.failure(IllegalStateException("VPN 检测未接线"))

    /** Per-source health, computed by `OperationsRepository`. */
    fun observeOperations(): Flow<OperationsSnapshot> = emptyFlow()

    suspend fun refreshSource(sourceId: String, kind: ContentSourceKind): Result<Unit> =
        Result.failure(IllegalStateException("来源刷新未接线"))

    suspend fun clearSourceDiagnostic(sourceId: String): Result<Unit> =
        Result.failure(IllegalStateException("来源诊断未接线"))

    /**
     * Releases adapter-owned resources (the DoH HTTP client). Default is a no-op so
     * stateless fakes and previews need no lifecycle bookkeeping; safe to call twice.
     */
    fun close() {}

    /* --------------------------------------------------------------------- */
    /* 第三方服务 (consent)                                                   */
    /* --------------------------------------------------------------------- */

    /**
     * The user's third-party consent decisions, read from the same repository the
     * transport gate consults.
     *
     * Defaults fail with an explicit message so a fake or a graph without consent
     * wiring renders “第三方服务未接线” instead of an empty list that reads as
     * “nothing to decide” — which would be a privacy claim the app cannot back.
     */
    suspend fun consentState(): Result<ConsentState> =
        Result.failure(IllegalStateException("第三方服务未接线"))

    /**
     * Records an answer for [services] only.
     *
     * Declining a service that was already consented revokes it: the repository drops
     * the id from the consented set, and the transport gate refuses its hosts on the
     * very next request. A failure here is a real failure — nothing was written.
     */
    suspend fun answerConsent(
        services: List<ThirdPartyService>,
        consented: Boolean,
    ): Result<Unit> = Result.failure(IllegalStateException("第三方服务未接线"))

    /* --------------------------------------------------------------------- */
    /* 备份与恢复                                                            */
    /* --------------------------------------------------------------------- */

    /**
     * The app's own JSON bundle. [ai.saniou.thread.domain.repository.SyncRepository]
     * is the real source; the defaults below fail with an explicit message so a fake
     * or a preview without a sync graph renders "备份未接线" instead of a fake success.
     */
    suspend fun exportUserData(): Result<UserDataExport> = Result.failure(backupNotWired())

    suspend fun importUserData(payload: String): Result<UserDataImportReport> =
        Result.failure(backupNotWired())

    /** Stored WebDAV config, or `null` when none is configured. */
    fun observeWebDavConfig(): Flow<WebDavConfig?> = emptyFlow()

    /** `null` clears the stored config; a blank password is written as blank. */
    suspend fun saveWebDavConfig(config: WebDavConfig?): Result<Unit> =
        Result.failure(backupNotWired())

    /** [force] overwrites a remote file this device did not last read. */
    suspend fun backupToWebDav(force: Boolean = false): Result<UserDataExport> =
        Result.failure(backupNotWired())

    suspend fun restoreFromWebDav(): Result<UserDataImportReport> =
        Result.failure(backupNotWired())

    /** True when this host has a real "save as…" dialog (desktop). */
    val canSaveExportFile: Boolean get() = false

    /** Writes the export to a user-chosen file and returns the path. */
    suspend fun saveExportFile(fileName: String, payload: String): Result<String> =
        Result.failure(IllegalStateException("当前宿主没有保存文件的入口"))

    /** True when this host can pick an existing export file to import. */
    val canReadImportFile: Boolean get() = false

    suspend fun readImportFile(): Result<String> =
        Result.failure(IllegalStateException("当前宿主没有读取文件的入口"))

    /**
     * Clipboard write for the "复制 JSON" fallback; no-op unless [canCopyText].
     *
     * A `Result` on purpose: [canCopyText] is only a capability flag, and a write that
     * throws must not be reported as a saved backup. Failure is reported; success means
     * the platform clipboard accepted the text. The default fails.
     */
    fun copyText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    val canCopyText: Boolean get() = false

    /* --------------------------------------------------------------------- */
    /* 存储                                                                  */
    /* --------------------------------------------------------------------- */

    /** Real sizes of the database files and the image cache directory. */
    suspend fun storageSnapshot(): Result<ThreadStorageSnapshot> =
        Result.failure(IllegalStateException("存储读取未接线"))

    /** Deletes the image cache contents; returns the bytes the filesystem freed. */
    suspend fun clearImageCache(): Result<Long> =
        Result.failure(IllegalStateException("存储清理未接线"))

    suspend fun clearHistory(): Result<Unit> =
        Result.failure(IllegalStateException("历史未接线"))

    /** Discards every saved post draft; returns how many were removed. */
    suspend fun clearDrafts(): Result<Int> =
        Result.failure(IllegalStateException("草稿未接线"))

    /** Stored storage preferences; absent keys read as defaults. */
    suspend fun loadStoragePreferences(): Result<StoragePreferences> =
        Result.success(StoragePreferences())

    suspend fun saveStoragePreferences(prefs: StoragePreferences): Result<Unit> =
        Result.failure(IllegalStateException("存储偏好未接线"))

    /* --------------------------------------------------------------------- */
    /* 实验性                                                                */
    /* --------------------------------------------------------------------- */

    /** Stored unlock + the two experimental flags; absent keys read as defaults. */
    suspend fun loadExperimentalPreferences(): Result<SettingsExperimentalPreferences> =
        Result.success(SettingsExperimentalPreferences())

    suspend fun saveExperimentalPreferences(
        preferences: SettingsExperimentalPreferences,
    ): Result<Unit> = Result.failure(IllegalStateException("实验性设置未接线"))

    /* --------------------------------------------------------------------- */
    /* 屏蔽规则                                                              */
    /* --------------------------------------------------------------------- */

    /**
     * The reader's block rules and the hide mode, as persisted.
     *
     * Both travel together because the section renders one list plus one mode row; a fake or a
     * preview without a store fails here and the section says 屏蔽规则未接线 instead of
     * pretending the reader has no rules.
     */
    suspend fun blockRules(): Result<BlockRules> =
        Result.failure(IllegalStateException("屏蔽规则未接线"))

    suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
    ): Result<BlockRules> = Result.failure(IllegalStateException("屏蔽规则未接线"))

    suspend fun addUserRule(
        userName: String,
        scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
    ): Result<BlockRules> = Result.failure(IllegalStateException("屏蔽规则未接线"))

    suspend fun removeBlockRule(id: Long): Result<BlockRules> =
        Result.failure(IllegalStateException("屏蔽规则未接线"))

    suspend fun saveBlockHideMode(mode: BlockHideMode): Result<BlockRules> =
        Result.failure(IllegalStateException("屏蔽规则未接线"))
}

/** The persisted 屏蔽规则 state, returned by every write so the page shows what landed. */
data class BlockRules(
    val rules: List<ContentBlock> = emptyList(),
    val hideMode: BlockHideMode = BlockHideMode.TIP,
)

private fun backupNotWired(): Throwable = IllegalStateException("备份未接线")
