package ai.saniou.thread.domain.usecase.refresh

import ai.saniou.thread.domain.refresh.RefreshFailureKind
import ai.saniou.thread.domain.refresh.RefreshStatus
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.usecase.support.FakeRefreshCoordinator
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ObserveRefreshDiagnosticsUseCaseTest {
    @Test
    fun exposesCoordinatorStates() = runTest {
        val coordinator = FakeRefreshCoordinator()
        val state = RefreshTaskState(
            key = "source:nmb",
            label = "NMB",
            status = RefreshStatus.FAILED,
            attempt = 2,
            startedAtEpochMillis = 10,
            finishedAtEpochMillis = 20,
            failureKind = RefreshFailureKind.OFFLINE,
        )
        (coordinator.states).value = mapOf(state.key to state)

        val states = ObserveRefreshDiagnosticsUseCase(coordinator)()

        assertSame(coordinator.states, states)
        assertEquals(state, states.value["source:nmb"])
        assertTrue(coordinator.executedKeys.isEmpty())
    }
}
