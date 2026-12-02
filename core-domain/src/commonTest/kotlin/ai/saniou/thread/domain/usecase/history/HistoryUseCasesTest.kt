package ai.saniou.thread.domain.usecase.history

import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.usecase.support.FakeHistoryRepository
import ai.saniou.thread.domain.usecase.support.testInstant
import ai.saniou.thread.domain.usecase.support.topic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class HistoryUseCasesTest {
    @Test
    fun getHistoryDefaultsToNoTypeFilter() = runTest {
        val repository = FakeHistoryRepository()

        val flow = GetHistoryUseCase(repository)()

        assertSame(repository.historyFlow, flow)
        assertEquals(listOf<String?>(null), repository.typeFilters)
    }

    @Test
    fun getHistoryForwardsTypeFilter() = runTest {
        val repository = FakeHistoryRepository()

        GetHistoryUseCase(repository)("article")

        assertEquals(listOf<String?>("article"), repository.typeFilters)
    }

    @Test
    fun addHistoryForwardsItem() = runTest {
        val repository = FakeHistoryRepository()
        val item = HistoryPost(post = topic(id = "t6"), accessTime = testInstant)

        AddHistoryUseCase(repository)(item)

        assertEquals(listOf<ai.saniou.thread.domain.model.history.HistoryItem>(item), repository.added)
        assertEquals(testInstant, repository.added.single().accessTime)
    }

    @Test
    fun historyFlowFromRepositoryIsUnchanged() = runTest {
        val repository = FakeHistoryRepository().apply { historyFlow = flowOf(androidx.paging.PagingData.empty()) }

        val flow = GetHistoryUseCase(repository)("post")

        assertSame(repository.historyFlow, flow)
    }
}
