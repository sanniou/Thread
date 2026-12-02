package ai.saniou.forum.workflow.search

import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [SearchViewModel]: constructor arguments become holder dependencies,
 * `isChannelScoped` mirrors the holder dependency, and events are forwarded verbatim.
 */
class SearchViewModelTest {

    @Test
    fun initialQueryAndChannelScopeAreWiredIntoTheHolder() = runForumViewModelTest {
        val viewModel = SearchViewModel(
            sourceId = TEST_SOURCE_ID,
            repository = FakeForumSearchRepository(),
            channelId = "channel-1",
            channelName = "Channel",
            initialQuery = "kotlin",
        )

        assertEquals("kotlin", viewModel.state.value.query)
        assertEquals(SearchContract.SearchType.THREAD, viewModel.state.value.searchType)
        assertTrue(viewModel.isChannelScoped)
        assertTrue(viewModel.state.value.isChannelScoped)
    }

    @Test
    fun aGlobalSearchIsNotChannelScoped() = runForumViewModelTest {
        val viewModel = SearchViewModel(
            sourceId = TEST_SOURCE_ID,
            repository = FakeForumSearchRepository(),
        )

        assertFalse(viewModel.isChannelScoped)
        assertFalse(viewModel.state.value.isChannelScoped)
    }

    @Test
    fun queryEventsAreForwardedToTheHolder() = runForumViewModelTest {
        val viewModel = SearchViewModel(
            sourceId = TEST_SOURCE_ID,
            repository = FakeForumSearchRepository(),
        )

        viewModel.onEvent(SearchContract.Event.QueryChanged("android"))
        assertEquals("android", viewModel.state.value.query)

        viewModel.onEvent(SearchContract.Event.ClearQuery)
        assertEquals("", viewModel.state.value.query)
    }

    @Test
    fun channelScopedSearchIgnoresTypeSwitching() = runForumViewModelTest {
        val viewModel = SearchViewModel(
            sourceId = TEST_SOURCE_ID,
            repository = FakeForumSearchRepository(),
            channelId = "channel-1",
            channelName = "Channel",
        )
        runCurrent()

        viewModel.onEvent(SearchContract.Event.TypeChanged(SearchContract.SearchType.REPLY))

        assertEquals(SearchContract.SearchType.THREAD, viewModel.state.value.searchType)
    }

    @Test
    fun suggestionsAreOnlyEnabledWhenTheUseCaseIsProvided() = runForumViewModelTest {
        val withoutSuggestions = SearchViewModel(
            sourceId = TEST_SOURCE_ID,
            repository = FakeForumSearchRepository(),
        )
        assertFalse(withoutSuggestions.state.value.supportsSuggestions)

        val withSuggestions = SearchViewModel(
            sourceId = TEST_SOURCE_ID,
            repository = FakeForumSearchRepository(),
            getSearchSuggestions = GetSearchSuggestionsUseCase(FakeForumSearchRepository()),
            sourceRepository = FakeSourceRepository(testSource(supportsSearchSuggestions = true)),
        )
        assertTrue(withSuggestions.state.value.supportsSuggestions)
    }
}
