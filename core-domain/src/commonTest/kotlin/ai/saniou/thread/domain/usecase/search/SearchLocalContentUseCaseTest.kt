package ai.saniou.thread.domain.usecase.search

import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.usecase.support.FakeGlobalSearchRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SearchLocalContentUseCaseTest {
    @Test
    fun forwardsQueryTypesAndLimitToRepository() = runTest {
        val repository = FakeGlobalSearchRepository().apply {
            response = GlobalSearchResponse(
                query = "kotlin",
                results = emptyList(),
                topicCount = 2,
                commentCount = 1,
                articleCount = 3,
            )
        }

        val result = SearchLocalContentUseCase(repository)(
            query = "kotlin",
            types = setOf(GlobalSearchType.TOPIC, GlobalSearchType.ARTICLE),
            limitPerType = 5,
        )

        assertEquals(6, result.totalCount)
        assertEquals(1, repository.calls.size)
        assertEquals("kotlin", repository.calls.single().query)
        assertEquals(setOf(GlobalSearchType.TOPIC, GlobalSearchType.ARTICLE), repository.calls.single().types)
        assertEquals(5, repository.calls.single().limitPerType)
    }

    @Test
    fun defaultsToEveryTypeAndTwelvePerType() = runTest {
        val repository = FakeGlobalSearchRepository()

        SearchLocalContentUseCase(repository)("query")

        val call = repository.calls.single()
        assertEquals(GlobalSearchType.entries.toSet(), call.types)
        assertEquals(12, call.limitPerType)
    }

    @Test
    fun propagatesRepositoryFailure() = runTest {
        val repository = object : ai.saniou.thread.domain.repository.GlobalSearchRepository {
            override suspend fun search(
                query: String,
                types: Set<GlobalSearchType>,
                limitPerType: Long,
            ): GlobalSearchResponse = error("index unavailable")
        }

        val error = kotlin.test.assertFailsWith<IllegalStateException> {
            SearchLocalContentUseCase(repository)("query")
        }

        assertEquals("index unavailable", error.message)
    }

    @Test
    fun returnsEmptyResponseUnchanged() = runTest {
        val repository = FakeGlobalSearchRepository()

        val result = SearchLocalContentUseCase(repository)("missing")

        assertEquals(0, result.totalCount)
        assertSame(repository.response, result)
    }
}
