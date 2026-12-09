package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.repository.SearchHistoryRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * 搜索词历史存在本机 settings 文档里（`key_value` 行），所以它和外观设置一样跨启动保留。
 *
 * 没有新表、没有 schema 迁移：列表本身序列化成一行 JSON。读失败按"没有历史"处理，
 * 因为一个读不出来的历史不该阻止用户搜索。
 */
class SearchHistoryRepositoryImpl(
    private val settings: SettingsRepository,
) : SearchHistoryRepository {

    override fun observeRecent(limit: Int): Flow<List<String>> =
        settings.observeValue<List<String>>(KEY)
            .map { stored -> stored.orEmpty().take(limit.coerceAtLeast(0)) }
            .catch { emit(emptyList()) }

    override suspend fun record(query: String) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return
        val current = settings.getValue<List<String>>(KEY).orEmpty()
        val next = (listOf(normalized) + current.filter { it != normalized })
            .take(SearchHistoryRepository.MAX_ENTRIES)
        settings.saveValue<List<String>>(KEY, next)
    }

    override suspend fun clear() {
        settings.saveValue<List<String>>(KEY, null)
    }

    companion object {
        const val KEY: String = "search_history_v1"
    }
}
