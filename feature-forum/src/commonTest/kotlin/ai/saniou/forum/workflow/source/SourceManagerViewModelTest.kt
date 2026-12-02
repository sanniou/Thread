package ai.saniou.forum.workflow.source

import ai.saniou.forum.workflow.FakeSourceCatalog
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.usecase.source.ObserveSourceDescriptorsUseCase
import ai.saniou.thread.domain.usecase.source.RemoveSourceDescriptorUseCase
import ai.saniou.thread.domain.usecase.source.SetSourceEnabledUseCase
import ai.saniou.thread.domain.usecase.source.UpsertSourceDescriptorUseCase
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter tests for [SourceManagerViewModel]: catalog observation is exposed unchanged and the
 * editor events are forwarded to the holder.
 */
class SourceManagerViewModelTest {

    @Test
    fun observedDescriptorsAreExposedByTheAdapter() = runForumViewModelTest {
        val harness = SourceManagerHarness()

        val viewModel = harness.createViewModel()
        assertTrue(viewModel.state.value.isLoading)

        runCurrent()

        assertEquals(listOf("discourse-1"), viewModel.state.value.descriptors.map { it.id })
        assertFalse(viewModel.state.value.isLoading)
        assertFalse(viewModel.state.value.showEditor)
    }

    @Test
    fun editorEventsAreForwardedToTheHolder() = runForumViewModelTest {
        val harness = SourceManagerHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(SourceManagerContract.Event.AddDiscourse)
        assertTrue(viewModel.state.value.showEditor)
        assertNull(viewModel.state.value.editing)

        viewModel.onEvent(SourceManagerContract.Event.Edit(harness.descriptor))
        assertEquals(harness.descriptor, viewModel.state.value.editing)

        viewModel.onEvent(SourceManagerContract.Event.DismissEditor)
        assertFalse(viewModel.state.value.showEditor)
        assertNull(viewModel.state.value.editing)
    }

    @Test
    fun catalogMutationsGoThroughTheInjectedUseCases() = runForumViewModelTest {
        val harness = SourceManagerHarness()
        harness.catalog.descriptors.let { descriptors ->
            // The holder observes the catalog; the test only verifies ViewModel delegation.
            assertTrue(descriptors.value.isNotEmpty())
        }
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(SourceManagerContract.Event.SetEnabled("discourse-1", false))
        runCurrent()

        assertEquals(listOf("discourse-1" to false), harness.catalog.enabledCalls)
    }
}

private class SourceManagerHarness {
    val descriptor = SourceDescriptor(
        id = "discourse-1",
        type = SourceType.DISCOURSE,
        displayName = "Discourse",
        baseUrl = "https://discourse.example.com/",
    )
    val catalog = FakeSourceCatalog(initialDescriptors = listOf(descriptor))

    fun createViewModel(): SourceManagerViewModel = SourceManagerViewModel(
        observeDescriptors = ObserveSourceDescriptorsUseCase(catalog),
        upsertDescriptor = UpsertSourceDescriptorUseCase(catalog),
        setSourceEnabled = SetSourceEnabledUseCase(catalog),
        removeDescriptor = RemoveSourceDescriptorUseCase(catalog),
    )
}
