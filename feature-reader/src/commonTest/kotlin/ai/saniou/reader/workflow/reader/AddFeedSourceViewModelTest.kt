package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Adapter tests for [AddFeedSourceViewModel]. The wizard is not a Voyager ScreenModel, so the
 * adapter owns the scope it hands to the holder; these tests pass the test scheduler explicitly
 * through the production `scope` parameter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AddFeedSourceViewModelTest {

    @Test
    fun aNewWizardExposesTheUrlStepFromTheHolder() = runTest {
        val viewModel = viewModel(testScheduler)

        assertEquals(AddFeedSourceUiState.Step.ENTER_URL, viewModel.uiState.value.step)
        assertEquals("", viewModel.uiState.value.url)
        assertNull(viewModel.uiState.value.source)
    }

    @Test
    fun editingAnExistingSourceStartsOnTheConfirmationStep() = runTest {
        val source = testFeedSource("existing")
        val viewModel = viewModel(testScheduler, sourceToEdit = source)

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, viewModel.uiState.value.step)
        assertEquals(source, viewModel.uiState.value.source)
    }

    @Test
    fun urlAnalysisIsForwardedAndTheDraftIsConfirmable() = runTest {
        val viewModel = viewModel(testScheduler)

        viewModel.onUrlEntered("https://example.com/feed.rss")

        val state = viewModel.uiState.value
        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, state.step)
        assertEquals("https://example.com/feed.rss", state.url)
        assertEquals("https://example.com/feed.rss", state.source?.url)
    }

    @Test
    fun backSelectionAndConfirmArePureDelegation() = runTest {
        val saved = mutableListOf<FeedSource>()
        val viewModel = viewModel(testScheduler)
        val source = testFeedSource("picked")

        viewModel.onSourceSelected(source)
        assertEquals(source, viewModel.uiState.value.source)

        viewModel.onConfirm(source) { saved += source }
        assertEquals(listOf(source), saved)
        assertEquals(source, viewModel.uiState.value.source)

        viewModel.onBack()
        assertEquals(AddFeedSourceUiState.Step.ENTER_URL, viewModel.uiState.value.step)
        assertNull(viewModel.uiState.value.source)
    }
}

private fun TestScope.viewModel(
    scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
    sourceToEdit: FeedSource? = null,
): AddFeedSourceViewModel = AddFeedSourceViewModel(
    sourceToEdit = sourceToEdit,
    urlAnalyzer = UrlAnalyzer(),
    scope = CoroutineScope(StandardTestDispatcher(scheduler)),
)
