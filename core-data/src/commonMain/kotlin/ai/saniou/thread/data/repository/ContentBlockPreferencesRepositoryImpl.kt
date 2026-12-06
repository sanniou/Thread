package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.block.ContentBlockPreferences
import ai.saniou.thread.domain.repository.ContentBlockPreferencesRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class ContentBlockPreferencesRepositoryImpl(
    private val settings: SettingsRepository,
) : ContentBlockPreferencesRepository {
    override fun observe(): Flow<ContentBlockPreferences> =
        settings.observeValue<ContentBlockPreferences>(ContentBlockPreferences.SETTINGS_KEY)
            .map { it ?: ContentBlockPreferences.Default }
            .catch { emit(ContentBlockPreferences.Default) }

    override suspend fun save(preferences: ContentBlockPreferences) {
        settings.saveValue(ContentBlockPreferences.SETTINGS_KEY, preferences)
    }

    override suspend fun reset() {
        settings.saveValue<ContentBlockPreferences>(ContentBlockPreferences.SETTINGS_KEY, null)
    }
}
