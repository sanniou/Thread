package ai.saniou.thread.domain.usecase.workspace

import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.usecase.support.FakeWorkspaceRestorationRepository
import ai.saniou.thread.domain.usecase.support.FakeWorkspaceSessionRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class WorkspaceUseCasesTest {
    @Test
    fun observeReturnsRepositoryFlow() = runTest {
        val session = WorkspaceSession(destination = WorkspaceDestination.READER)
        val repository = FakeWorkspaceSessionRepository().apply { sessionFlow = flowOf(session) }

        val result = ObserveWorkspaceSessionUseCase(repository)().toList()

        assertEquals(listOf(session), result)
    }

    @Test
    fun saveForwardsSession() = runTest {
        val repository = FakeWorkspaceSessionRepository()
        val session = WorkspaceSession(destination = WorkspaceDestination.SETTINGS)

        SaveWorkspaceSessionUseCase(repository)(session)

        assertEquals(listOf(session), repository.saved)
    }

    @Test
    fun updateForwardsTransform() = runTest {
        val repository = FakeWorkspaceSessionRepository()
        val useCase = UpdateWorkspaceSessionUseCase(repository)

        useCase { it.copy(globalSearchQuery = "kotlin") }

        val transform = repository.transforms.single()
        val updated = transform(WorkspaceSession())
        assertEquals("kotlin", updated.globalSearchQuery)
    }

    @Test
    fun validateReturnsAvailabilityAndForwardsReference() = runTest {
        val repository = FakeWorkspaceRestorationRepository().apply { available = false }
        val reference = RestorableContentReference(
            kind = RestorableContentKind.TOPIC,
            id = "t1",
            sourceId = "nmb",
            workspace = WorkspaceDestination.FORUM,
        )

        val result = ValidateRestorableContentUseCase(repository)(reference)

        assertEquals(false, result)
        assertEquals(listOf(reference), repository.calls)
    }

    @Test
    fun validateReturnsTrueForAvailableArticle() = runTest {
        val repository = FakeWorkspaceRestorationRepository()
        val reference = RestorableContentReference(
            kind = RestorableContentKind.ARTICLE,
            id = "a1",
            workspace = WorkspaceDestination.READER,
        )

        assertEquals(true, ValidateRestorableContentUseCase(repository)(reference))
    }

    @Test
    fun observeUsesRepositoryFlowInstance() = runTest {
        val repository = FakeWorkspaceSessionRepository()

        val flow = ObserveWorkspaceSessionUseCase(repository)()

        assertSame(repository.sessionFlow, flow)
    }
}
