package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.repository.SearchHistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The query log is one settings row: newest first, de-duplicated, capped, and absent
 * until something is really recorded — which is exactly the condition the Search empty
 * state uses to decide whether to paint 热门搜索 at all.
 */
class SearchHistoryRepositoryImplTest {

    @Test
    fun noHistoryReadsAsAnEmptyList() = runTest {
        val repository = SearchHistoryRepositoryImpl(InMemorySettings())
        assertEquals(emptyList(), repository.observeRecent().first())
    }

    @Test
    fun recordPutsTheNewestQueryFirstAndDeduplicates() = runTest {
        val repository = SearchHistoryRepositoryImpl(InMemorySettings())
        repository.record("Arch Linux")
        repository.record("Pi Coding Agent")
        repository.record("Arch Linux")

        assertEquals(
            listOf("Arch Linux", "Pi Coding Agent"),
            repository.observeRecent().first(),
        )
    }

    @Test
    fun blankQueriesAreNotRecorded() = runTest {
        val repository = SearchHistoryRepositoryImpl(InMemorySettings())
        repository.record("   ")
        repository.record("")
        assertEquals(emptyList(), repository.observeRecent().first())
    }

    @Test
    fun theLogIsCappedAtTheDeclaredMaximum() = runTest {
        val repository = SearchHistoryRepositoryImpl(InMemorySettings())
        repeat(SearchHistoryRepository.MAX_ENTRIES + 5) { index -> repository.record("q$index") }

        val stored = repository.observeRecent(limit = Int.MAX_VALUE).first()
        assertEquals(SearchHistoryRepository.MAX_ENTRIES, stored.size)
        assertEquals("q${SearchHistoryRepository.MAX_ENTRIES + 4}", stored.first())
    }

    @Test
    fun limitTrimsTheReadWithoutDroppingStoredEntries() = runTest {
        val repository = SearchHistoryRepositoryImpl(InMemorySettings())
        repository.record("one")
        repository.record("two")
        repository.record("three")

        assertEquals(listOf("three", "two"), repository.observeRecent(limit = 2).first())
        assertEquals(3, repository.observeRecent(limit = Int.MAX_VALUE).first().size)
    }

    @Test
    fun clearEmptiesTheLog() = runTest {
        val repository = SearchHistoryRepositoryImpl(InMemorySettings())
        repository.record("anything")
        repository.clear()
        assertEquals(emptyList(), repository.observeRecent().first())
    }
}

/** Typed key/value store over a MutableStateFlow, mirroring the real settings repository. */
private class InMemorySettings : ai.saniou.thread.domain.repository.SettingsRepository {
    private val values = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Any>>(emptyMap())

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) {
        values.value = if (value == null) values.value - key else values.value + (key to value)
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? =
        values.value[key] as? T

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType) =
        values.map { it[key] as? T }
}
