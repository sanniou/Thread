package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.settings.AppearancePreferences
import kotlinx.coroutines.flow.Flow

/**
 * The narrow port the Settings page needs.
 *
 * The production adapter ([ai.saniou.thread.v2.wiring.DomainSettingsDependenciesV2])
 * delegates to `AppearanceRepository` and `SourceRepository`; tests and previews
 * supply fakes. `save`/`reset` return [Result] so the page can roll back an
 * optimistic change instead of pretending it persisted.
 */
interface SettingsDependenciesV2 {
    fun observe(): Flow<AppearancePreferences>

    suspend fun save(preferences: AppearancePreferences): Result<Unit>

    suspend fun reset(): Result<Unit>

    /** Enabled source catalog in catalog order; never a fabricated list. */
    fun sources(): List<SourceSettingV2>
}
