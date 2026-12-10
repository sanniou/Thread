package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.settings.NotificationPreferences
import kotlinx.coroutines.flow.Flow

/** One persisted notification document; the key is owned by the model. */
interface NotificationPreferencesRepository {
    fun observe(): Flow<NotificationPreferences>
    suspend fun save(preferences: NotificationPreferences)
}
