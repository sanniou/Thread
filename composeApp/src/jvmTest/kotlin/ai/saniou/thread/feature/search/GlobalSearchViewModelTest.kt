package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import ai.saniou.thread.feature.FakeAppGlobalSearchRepository
import ai.saniou.thread.feature.FakeAppSourceRepository
import ai.saniou.thread.feature.FakeAppWorkspaceSessionRepository
import ai.saniou.thread.feature.runAppViewModelTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Adapter tests for [GlobalSearchViewModel]: local search, workspace persistence and smart
 * collections are wired by the adapter; events and the open-result effect are forwarded.
 */
class GlobalSearchViewModelTest {

    @Test
    fun exposesTheHolderInitialQueryAndTypeSelection() = runAppViewModelTest {
        val viewModel = GlobalSearchViewModelHarness().createViewModel()

        assertEquals("", viewModel.state.value.query)
        assertEquals(GlobalSearchType.entries.toSet(), viewModel.state.value.selectedTypes)
        assertEquals(emptyList(), viewModel.state.value.smartCollections)
    }

    @Test
    fun queryEventsAreForwardedToTheHolder() = runAppViewModelTest {
        val viewModel = GlobalSearchViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(GlobalSearchContract.Event.QueryChanged("kotlin"))
        assertEquals("kotlin", viewModel.state.value.query)
    }

    @Test
    fun openEmitsTheNavigationEffect() = runAppViewModelTest {
        val viewModel = GlobalSearchViewModelHarness().createViewModel()
        val effects = mutableListOf<GlobalSearchContract.Effect>()
        backgroundScope.launch { viewModel.effects.collect { effects += it } }
        runCurrent()

        val result = GlobalSearchResult(
            type = GlobalSearchType.TOPIC,
            id = "topic-1",
            sourceId = "tieba",
            sourceName = "Tieba",
            title = "Title",
            snippet = "snippet",
            publishedAtEpochMillis = 1L,
        )
        viewModel.open(result)
        runCurrent()

        assertEquals(1, effects.size)
        assertEquals(GlobalSearchContract.Effect.OpenResult(result), effects.single())
    }

    @Test
    fun suggestionsAreOptionalConstructorDependencies() = runAppViewModelTest {
        val withoutSuggestions = GlobalSearchViewModelHarness().createViewModel()
        assertFalse(withoutSuggestions.state.value.supportsSuggestions)
    }
}

private class GlobalSearchViewModelHarness {
    private val repository = FakeAppGlobalSearchRepository()
    private val workspace = FakeAppWorkspaceSessionRepository()

    fun createViewModel(): GlobalSearchViewModel = GlobalSearchViewModel(
        searchLocalContent = SearchLocalContentUseCase(repository),
        observeWorkspaceSession = ObserveWorkspaceSessionUseCase(workspace),
        updateWorkspaceSession = UpdateWorkspaceSessionUseCase(workspace),
        smartCollectionRepository = FakeSearchCollectionsRepository(),
        getSearchSuggestions = null,
        sourceRepository = FakeAppSourceRepository(),
    )
}
