package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SourceSettingV2
import kotlinx.coroutines.flow.Flow

/**
 * Production Settings port: appearance goes to `AppearanceRepository`, source
 * rows come from the live `SourceRepository` catalog.
 *
 * `SourceRepository.observeAvailableSources()` only exposes **enabled** sources,
 * so every row here is enabled and no disabled source is fabricated. Listing
 * disabled sources would require `SourceCatalog.descriptors`, which is outside
 * this port's contract.
 */
class DomainSettingsDependenciesV2(
    private val appearanceRepository: AppearanceRepository,
    private val sourceRepository: SourceRepository,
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
