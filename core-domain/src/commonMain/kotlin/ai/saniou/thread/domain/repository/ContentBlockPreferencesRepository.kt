package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.block.ContentBlockPreferences
import kotlinx.coroutines.flow.Flow

/** Local block presentation settings (tip vs fully hidden). */
interface ContentBlockPreferencesRepository {
    fun observe(): Flow<ContentBlockPreferences>
    suspend fun save(preferences: ContentBlockPreferences)
    suspend fun reset()
}
