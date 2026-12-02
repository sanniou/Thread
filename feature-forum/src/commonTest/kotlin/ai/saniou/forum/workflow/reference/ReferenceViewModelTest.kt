package ai.saniou.forum.workflow.reference

import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.thread.domain.usecase.post.GetReferenceUseCase
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Adapter tests for [ReferenceViewModel]: the single-use-case constructor is wired into the
 * holder, and the get/clear events are forwarded without extra state.
 */
class ReferenceViewModelTest {

    @Test
    fun startsWithAnEmptyReference() = runForumViewModelTest {
        val viewModel = ReferenceViewModel(GetReferenceUseCase(FakeReferenceRepository()))

        assertEquals(ReferenceUiState(), viewModel.state.value)
        assertEquals(viewModel.state.value, viewModel.uiState.value)
    }

    @Test
    fun getReferenceLoadsThroughTheInjectedRepository() = runForumViewModelTest {
        val repository = FakeReferenceRepository(
            handler = { id -> kotlinx.coroutines.flow.flowOf(testComment("$id", "quoted")) },
        )
        val viewModel = ReferenceViewModel(GetReferenceUseCase(repository))

        viewModel.onEvent(ReferenceContract.Event.GetReference(5))
        runCurrent()

        assertEquals(listOf(5L), repository.requests)
        assertEquals("quoted", viewModel.state.value.reply?.content)
        assertFalse(viewModel.state.value.isLoading)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun clearResetsTheLoadedReference() = runForumViewModelTest {
        val viewModel = ReferenceViewModel(GetReferenceUseCase(FakeReferenceRepository()))
        viewModel.onEvent(ReferenceContract.Event.GetReference(1))
        runCurrent()
        assertEquals("1", viewModel.state.value.reply?.id)

        viewModel.onEvent(ReferenceContract.Event.Clear)

        assertNull(viewModel.state.value.reply)
        assertFalse(viewModel.state.value.isLoading)
    }
}
