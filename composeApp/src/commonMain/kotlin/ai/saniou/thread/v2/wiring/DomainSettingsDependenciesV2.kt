package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.network.doh.DohHealthSnapshot
import ai.saniou.thread.v2.settings.DohTestResult
import ai.saniou.thread.v2.settings.NetworkDohProviderV2
import ai.saniou.thread.v2.settings.NetworkSettingsV2
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SourceSettingV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Production Settings port: appearance goes to `AppearanceRepository`, source
 * rows come from the live `SourceRepository` catalog, and the network slice is
 * delegated to [DomainNetworkSettingsV2] (`SettingsRepository` + real DoH resolver).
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
 */
class DomainSettingsDependenciesV2(
    private val appearanceRepository: AppearanceRepository,
    private val sourceRepository: SourceRepository,
    private val networkSettings: DomainNetworkSettingsV2? = null,
) : SettingsDependenciesV2 {

    override fun observe(): Flow<AppearancePreferences> = appearanceRepository.observe()

    override suspend fun save(preferences: AppearancePreferences): Result<Unit> =
        runCatching { appearanceRepository.save(preferences) }

    override suspend fun reset(): Result<Unit> =
        runCatching { appearanceRepository.reset() }

    override fun sources(): List<SourceSettingV2> =
        sourceRepository.getAvailableSources()
            .distinctBy { it.id }
            .map { source -> source.toSourceSettingV2() }

    override fun observeDohHealth(): Flow<DohHealthSnapshot> =
        networkSettings?.observeDohHealth() ?: emptyFlow()

    override suspend fun loadNetworkSettings(): Result<NetworkSettingsV2> =
        networkSettings?.load() ?: Result.success(NetworkSettingsV2.Default)

    override suspend fun saveNetworkSettings(settings: NetworkSettingsV2): Result<Unit> =
        networkSettings?.save(settings)
            ?: Result.failure(IllegalStateException("网络设置尚未接线"))

    override suspend fun testDoh(
        provider: NetworkDohProviderV2,
        customUrl: String,
    ): Result<DohTestResult> = networkSettings?.testDoh(provider, customUrl)
        ?: Result.failure(IllegalStateException("DoH 诊断尚未接线"))

    override fun close() {
        networkSettings?.close()
    }
}

internal fun Source.toSourceSettingV2(): SourceSettingV2 = SourceSettingV2(
    id = id,
    name = name,
    // SourceRepository only exposes the enabled runtime catalog.
    enabled = true,
    capabilities = sourceCapabilityLabelsV2(capabilities),
)

/** Only capabilities the connector actually declares; no implied feature labels. */
internal fun sourceCapabilityLabelsV2(capabilities: SourceCapabilities): List<String> =
    buildList {
        if (capabilities.supportsChannelCatalog) add("板块")
        if (capabilities.supportsFeedAggregation) add("聚合")
        if (capabilities.supportsSearch) add("搜索")
        if (capabilities.supportsTopicCreation) add("发帖")
        if (capabilities.supportsReplies) add("回复")
        if (capabilities.supportsAttachments) add("附件")
        if (capabilities.supportsLogin) add("登录")
    }
