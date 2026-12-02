package ai.saniou.thread.domain.usecase.notice

import ai.saniou.thread.domain.usecase.support.FakeNoticeRepository
import ai.saniou.thread.domain.usecase.support.notice
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NoticeUseCasesTest {
    @Test
    fun getNoticeFetchesBeforeReturningLatest() = runTest {
        val expected = notice(id = "n9")
        val repository = FakeNoticeRepository().apply { latestFlow = flowOf(expected) }

        val result = GetNoticeUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
        assertEquals(1, repository.fetchCount)
    }

    @Test
    fun getNoticeReturnsNullWhenNothingCached() = runTest {
        val repository = FakeNoticeRepository().apply { latestFlow = flowOf(null) }

        val result = GetNoticeUseCase(repository)().toList()

        assertEquals(listOf(null), result)
    }

    @Test
    fun getNoticePropagatesFetchFailureWithoutReturningFlow() = runTest {
        val repository = FakeNoticeRepository().apply {
            fetchError = IllegalStateException("notice endpoint down")
        }

        val error = assertFailsWith<IllegalStateException> { GetNoticeUseCase(repository)() }

        assertEquals("notice endpoint down", error.message)
        assertEquals(1, repository.fetchCount)
    }

    @Test
    fun markAsReadForwardsId() = runTest {
        val repository = FakeNoticeRepository()

        MarkNoticeAsReadUseCase(repository)("n2")

        assertEquals(listOf("n2"), repository.readIds)
        assertTrue(repository.fetchCount == 0)
    }
}
