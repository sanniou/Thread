package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.repository.NotificationPreferencesRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class NotificationPreferencesRepositoryImpl(
    private val settings: SettingsRepository,
) : NotificationPreferencesRepository {
    override fun observe(): Flow<NotificationPreferences> =
        settings.observeValue<NotificationPreferences>(NotificationPreferences.SETTINGS_KEY)
            .map { it ?: NotificationPreferences.Default }
            .catch { emit(NotificationPreferences.Default) }

    override suspend fun save(preferences: NotificationPreferences) {
        settings.saveValue(NotificationPreferences.SETTINGS_KEY, preferences)
    }
}
