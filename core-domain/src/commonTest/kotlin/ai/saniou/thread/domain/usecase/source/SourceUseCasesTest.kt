package ai.saniou.thread.domain.usecase.source

import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.usecase.support.FakeSource
import ai.saniou.thread.domain.usecase.support.FakeSourceCatalog
import ai.saniou.thread.domain.usecase.support.FakeSourceRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SourceUseCasesTest {
    private val descriptor = SourceDescriptor(
        id = "tieba-main",
        type = SourceType.TIEBA,
        displayName = "贴吧",
    )

    @Test
    fun availableSourcesObservesRepositoryFlow() = runTest {
        val sources = listOf(FakeSource(id = "nmb", name = "NMB"))
        val repository = FakeSourceRepository().apply { sourcesFlow = flowOf(sources) }

        val result = GetAvailableSourcesUseCase(repository)().toList()

        assertEquals(listOf(sources), result)
        assertEquals(1, repository.observeCount)
    }

    @Test
    fun availableSourcesCurrentReturnsSnapshot() = runTest {
        val sources = listOf(FakeSource(id = "tieba", name = "贴吧"))
        val repository = FakeSourceRepository().apply { this.sources = sources }

        val result = GetAvailableSourcesUseCase(repository).current()

        assertEquals(sources, result)
    }

    @Test
    fun availableSourcesCanBeEmpty() = runTest {
        val repository = FakeSourceRepository()

        val result = GetAvailableSourcesUseCase(repository)().toList()

        assertEquals(listOf(emptyList<ai.saniou.thread.domain.repository.Source>()), result)
        assertTrue(GetAvailableSourcesUseCase(repository).current().isEmpty())
    }

    @Test
    fun descriptorsExposeCatalogStateFlow() = runTest {
        val catalog = FakeSourceCatalog()

        val descriptors = ObserveSourceDescriptorsUseCase(catalog)()

        assertSame(catalog.descriptors, descriptors)
        assertTrue(descriptors.value.isEmpty())
    }

    @Test
    fun upsertForwardsDescriptor() = runTest {
        val catalog = FakeSourceCatalog()

        UpsertSourceDescriptorUseCase(catalog)(descriptor)

        assertEquals(listOf(descriptor), catalog.upserted)
    }

    @Test
    fun setEnabledForwardsFlag() = runTest {
        val catalog = FakeSourceCatalog()

        SetSourceEnabledUseCase(catalog)("tieba-main", enabled = false)

        assertEquals(listOf("tieba-main" to false), catalog.enabledCalls)
    }

    @Test
    fun removeForwardsSourceId() = runTest {
        val catalog = FakeSourceCatalog()

        RemoveSourceDescriptorUseCase(catalog)("tieba-main")

        assertEquals(listOf("tieba-main"), catalog.removedIds)
    }
}
