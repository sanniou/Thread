package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.source.TrendSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrendRepositoryImplTest {
    @Test
    fun availableSourcesAndLookupUseTheInjectedSet() {
        TestDb().use { db ->
            val first = FakeTrendSource("nmb")
            val second = FakeTrendSource("tieba")
            val repository = TrendRepositoryImpl(setOf(first, second), db.database)

            assertEquals(setOf("nmb", "tieba"), repository.getAvailableTrendSources().map { it.id }.toSet())
            assertEquals(first, repository.getTrendSource("nmb"))
            assertEquals(second, repository.getTrendSource("tieba"))
            assertNull(repository.getTrendSource("missing"))
        }
    }

    @Test
    fun unknownSourceProducesAnEmptyPagingFlowWithoutFetching() = runBlocking {
        TestDb().use { db ->
            val source = FakeTrendSource("nmb")
            val repository = TrendRepositoryImpl(setOf(source), db.database)

            val emissions = repository
                .getTrendPagingData("missing", TrendTab("hot", "Hot"), TrendParams())
                .toList()

            assertTrue(emissions.isEmpty())
            assertEquals(0, source.fetchCalls)
        }
    }

    @Test
    fun knownSourceBuildsPagingDataWithoutEagerNetworkAccess() = runBlocking {
        TestDb().use { db ->
            val source = FakeTrendSource("nmb")
            val repository = TrendRepositoryImpl(setOf(source), db.database)

            val first = repository
                .getTrendPagingData("nmb", TrendTab("hot", "Hot"), TrendParams())
                .first()

            requireNotNull(first)
            assertEquals(0, source.fetchCalls)
        }
    }

    private class FakeTrendSource(
        override val id: String,
    ) : TrendSource {
        override val name: String = id
        var fetchCalls = 0

        override fun getTrendTabs(): List<TrendTab> = listOf(TrendTab("hot", "Hot"))

        override suspend fun fetchTrendData(
            tab: TrendTab,
            params: TrendParams,
            cursor: String?,
        ): Result<List<TrendItem>> {
            fetchCalls += 1
            return Result.success(emptyList())
        }

        override fun trendDataEnded(
            tab: TrendTab,
            params: TrendParams,
            trends: List<TrendItem>,
        ): Boolean = trends.isEmpty()
    }
}
