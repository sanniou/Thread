package ai.saniou.thread.domain.usecase.operations

import ai.saniou.thread.domain.model.operations.DiagnosticExport
import ai.saniou.thread.domain.usecase.support.FakeOperationsRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class OperationsUseCasesTest {
    @Test
    fun observeReturnsRepositoryFlow() = runTest {
        val repository = FakeOperationsRepository()

        val flow = ObserveOperationsUseCase(repository)()

        assertSame(repository.observeFlow, flow)
    }

    @Test
    fun observeEmitsSnapshot() = runTest {
        val expected = ai.saniou.thread.domain.model.operations.OperationsSnapshot(activeRefreshCount = 2)
        val repository = FakeOperationsRepository().apply { observeFlow = flowOf(expected) }

        val result = ObserveOperationsUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
    }

    @Test
    fun clearSourceDiagnosticForwardsSourceId() = runTest {
        val repository = FakeOperationsRepository()

        ClearSourceDiagnosticUseCase(repository)("nmb")

        assertEquals(listOf("nmb"), repository.clearedSourceIds)
    }

    @Test
    fun exportDiagnosticReturnsRepositoryPayload() = runTest {
        val expected = DiagnosticExport(payload = "{\"sources\":[]}", generatedAtEpochMillis = 42, sourceCount = 1)
        val repository = FakeOperationsRepository().apply { export = expected }

        val result = ExportDiagnosticUseCase(repository)()

        assertEquals(expected, result)
        assertEquals(1, repository.exportCount)
    }
}
