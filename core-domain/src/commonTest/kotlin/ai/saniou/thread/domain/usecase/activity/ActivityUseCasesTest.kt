package ai.saniou.thread.domain.usecase.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.usecase.support.FakeActivityCenterRepository
import ai.saniou.thread.domain.usecase.support.FakeProductActionExecutor
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ActivityUseCasesTest {
    @Test
    fun observeReturnsRepositoryFlow() = runTest {
        val snapshot = ActivityCenterSnapshot(
            items = listOf(
                ActivityItem(
                    id = "a1",
                    kind = ActivityKind.REFRESH,
                    state = ActivityState.READY,
                    title = "刷新",
                    summary = "等待",
                    occurredAtEpochMillis = 0,
                ),
            ),
        )
        val repository = FakeActivityCenterRepository().apply { observeFlow = flowOf(snapshot) }

        val result = ObserveActivityCenterUseCase(repository)().toList()

        assertEquals(listOf(snapshot), result)
        assertEquals(0, snapshot.runningCount)
    }

    @Test
    fun executeForwardsRequestAndReturnsResult() = runTest {
        val expected = ProductActionResult(message = "已刷新", affectedIds = setOf("nmb"))
        val executor = FakeProductActionExecutor().apply { result = Result.success(expected) }
        val request = ProductActionRequest(ProductActionType.REFRESH_SOURCE, sourceId = "nmb")

        val result = ExecuteProductActionUseCase(executor)(request)

        assertSame(expected, result.getOrThrow())
        assertEquals(listOf(request), executor.executed)
    }

    @Test
    fun executePropagatesFailure() = runTest {
        val executor = FakeProductActionExecutor().apply {
            result = Result.failure(IllegalStateException("conflict"))
        }

        val result = ExecuteProductActionUseCase(executor)(
            ProductActionRequest(ProductActionType.EXPORT_DIAGNOSTIC),
        )

        assertEquals("conflict", result.exceptionOrNull()?.message)
    }

    @Test
    fun runningConflictKeysReflectExecutorState() = runTest {
        val executor = FakeProductActionExecutor()
        val useCase = ExecuteProductActionUseCase(executor)

        assertTrue(useCase.runningConflictKeys.value.isEmpty())
        executor.runningConflictKeys.value = setOf("source:nmb")
        assertEquals(setOf("source:nmb"), useCase.runningConflictKeys.value)
    }

    @Test
    fun clearCompletedDelegatesToRepository() = runTest {
        val repository = FakeActivityCenterRepository()

        ClearCompletedActivitiesUseCase(repository)()

        assertEquals(1, repository.clearCount)
    }
}
