package ai.saniou.forum.workflow.search

import ai.saniou.forum.workflow.search.SearchContract.Event
import ai.saniou.forum.workflow.search.SearchContract.SearchType
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchStateHolderTest {

    @Test
    fun queryChangeSearchesOnlyAfterDebounce() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(repository)

        holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()
        assertTrue(repository.topicSearches.isEmpty())

        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS - 1)
        assertTrue(repository.topicSearches.isEmpty())

        advance(1)
        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "kotlin")),
            repository.topicSearches,
        )
    }

    @Test
    fun blankQueryDoesNotSearch() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(repository)

        holder.onEvent(Event.QueryChanged("   "))
        advance(400)

        assertEquals("   ", holder.state.value.query)
        assertTrue(repository.topicSearches.isEmpty())
    }

    @Test
    fun typeChangeSearchesImmediatelyWithTypeSpecificPager() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(repository)

        holder.onEvent(Event.QueryChanged("kotlin"))
        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        assertEquals(1, repository.topicSearches.size)

        holder.onEvent(Event.TypeChanged(SearchType.REPLY))
        runCurrent()
        assertEquals(SearchType.REPLY, holder.state.value.searchType)
        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "kotlin")),
            repository.commentSearches,
        )

        holder.onEvent(Event.TypeChanged(SearchType.CHANNEL))
        runCurrent()
        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "kotlin")),
            repository.channelSearches,
        )

        holder.onEvent(Event.TypeChanged(SearchType.USER))
        runCurrent()
        assertEquals(SearchType.USER, holder.state.value.searchType)
        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "kotlin")),
            repository.userSearches,
        )
    }

    @Test
    fun clearQueryClearsStateAndPagingAndStopsSearch() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(repository)

        holder.onEvent(Event.QueryChanged("kotlin"))
        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        assertNotSame(emptyFlow<PagingData<Topic>>(), holder.state.value.threadPagingData)

        holder.onEvent(Event.ClearQuery)
        runCurrent()

        val state = holder.state.value
        assertEquals("", state.query)
        assertTrue(state.suggestions.isEmpty())
        assertSame(emptyFlow<PagingData<Topic>>(), state.threadPagingData)

        val searches = repository.topicSearches.size
        advance(400)
        assertEquals(searches, repository.topicSearches.size)
    }

    @Test
    fun suggestionsLoadAfterDebounce() = runTest {
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { _, _ ->
                Result.success(listOf(testSuggestion("kotlin"), testSuggestion("kotlin coroutines")))
            }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.QueryChanged("kot"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS - 1)

        assertTrue(repository.suggestCalls.isEmpty())
        assertTrue(repository.topicSearches.isEmpty())

        advance(1)
        assertEquals(
            listOf(SuggestCall(TEST_SOURCE_ID, "kot", isForum = false)),
            repository.suggestCalls,
        )
        assertEquals(
            listOf("kotlin", "kotlin coroutines"),
            holder.state.value.suggestions.map { it.text },
        )
    }

    @Test
    fun suggestionsFailureClearsTheList() = runTest {
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { _, _ -> Result.success(listOf(testSuggestion("kotlin"))) }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.QueryChanged("kot"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(1, holder.state.value.suggestions.size)

        repository.suggestHandler = { _, _ ->
            Result.failure(IllegalStateException("suggest endpoint down"))
        }
        holder.onEvent(Event.QueryChanged("kotlin2"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)

        assertEquals(2, repository.suggestCalls.size)
        assertTrue(holder.state.value.suggestions.isEmpty())
    }

    @Test
    fun channelTypeRequestsForumSuggestions() = runTest {
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { _, _ -> Result.success(listOf(testSuggestion("测试吧", isForum = true))) }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.TypeChanged(SearchType.CHANNEL))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertTrue(repository.suggestCalls.isEmpty())

        holder.onEvent(Event.QueryChanged("测试吧"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)

        assertEquals(
            listOf(SuggestCall(TEST_SOURCE_ID, "测试吧", isForum = true)),
            repository.suggestCalls,
        )
        assertEquals(listOf("测试吧"), holder.state.value.suggestions.map { it.text })
    }

    @Test
    fun applySuggestionHidesSuggestionsAndConsumesKeyword() = runTest {
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { _, _ -> Result.success(listOf(testSuggestion("kotlin"))) }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.QueryChanged("kot"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(1, holder.state.value.suggestions.size)

        holder.onEvent(Event.ApplySuggestion(testSuggestion("  kotlin  ")))
        assertEquals("  kotlin  ", holder.state.value.query)
        assertTrue(holder.state.value.suggestions.isEmpty())
        assertEquals("kotlin", holder.state.value.consumedSuggestionQuery)

        val suggestCalls = repository.suggestCalls.size
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(suggestCalls, repository.suggestCalls.size)
        assertTrue(holder.state.value.suggestions.isEmpty())

        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS - SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "  kotlin  ")),
            repository.topicSearches,
        )
    }

    @Test
    fun typingAfterApplyReenablesSuggestions() = runTest {
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { keyword, _ ->
                Result.success(listOf(testSuggestion(keyword.uppercase())))
            }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.QueryChanged("kot"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        holder.onEvent(Event.ApplySuggestion(testSuggestion("kotlin")))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertTrue(holder.state.value.suggestions.isEmpty())

        holder.onEvent(Event.QueryChanged("next"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)

        assertEquals("next", holder.state.value.query)
        assertEquals(listOf("NEXT"), holder.state.value.suggestions.map { it.text })
    }

    @Test
    fun staleInFlightSuggestionDoesNotOverwriteNewerQuery() = runTest {
        val firstResponse = CompletableDeferred<Result<List<SearchSuggestion>>>()
        val secondResponse = CompletableDeferred<Result<List<SearchSuggestion>>>()
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { keyword, _ ->
                if (keyword == "first") firstResponse.await() else secondResponse.await()
            }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.QueryChanged("first"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(1, repository.suggestCalls.size)

        holder.onEvent(Event.QueryChanged("second"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(2, repository.suggestCalls.size)

        secondResponse.complete(Result.success(listOf(testSuggestion("second"))))
        runCurrent()
        assertEquals(listOf("second"), holder.state.value.suggestions.map { it.text })

        firstResponse.complete(Result.success(listOf(testSuggestion("first"))))
        runCurrent()
        assertEquals(listOf("second"), holder.state.value.suggestions.map { it.text })
    }

    @Test
    fun channelScopedSearchUsesChannelEndpointAndIgnoresTypeSwitch() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(
            repository = repository,
            channelId = "42",
            channelName = "测试吧",
        )

        assertTrue(holder.state.value.isChannelScoped)

        holder.onEvent(Event.QueryChanged("kotlin"))
        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS)

        assertEquals(
            listOf(ChannelSearchCall(TEST_SOURCE_ID, "42", "测试吧", "kotlin")),
            repository.inChannelSearches,
        )
        assertTrue(repository.topicSearches.isEmpty())

        holder.onEvent(Event.TypeChanged(SearchType.REPLY))
        runCurrent()

        assertEquals(SearchType.THREAD, holder.state.value.searchType)
        assertEquals(1, repository.inChannelSearches.size)
        assertTrue(repository.commentSearches.isEmpty())
    }

    @Test
    fun channelScopeFallsBackToChannelIdForName() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(repository, channelId = "42")

        holder.onEvent(Event.QueryChanged("kotlin"))
        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS)

        assertEquals(
            listOf(ChannelSearchCall(TEST_SOURCE_ID, "42", "42", "kotlin")),
            repository.inChannelSearches,
        )
    }

    @Test
    fun initialQuerySearchesOnStart() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(repository, initialQuery = "kotlin")

        runCurrent()
        assertEquals("kotlin", holder.state.value.query)
        assertTrue(repository.topicSearches.isEmpty())

        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "kotlin")),
            repository.topicSearches,
        )
    }

    @Test
    fun blankQueryClearsVisibleSuggestions() = runTest {
        val repository = FakeForumSearchRepository().apply {
            suggestHandler = { _, _ -> Result.success(listOf(testSuggestion("kotlin"))) }
        }
        val holder = createHolder(repository, suggestions = true)

        holder.onEvent(Event.QueryChanged("kot"))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        assertEquals(1, holder.state.value.suggestions.size)

        holder.onEvent(Event.QueryChanged("   "))
        advance(SearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)

        assertTrue(holder.state.value.suggestions.isEmpty())
    }

    @Test
    fun suggestionsStayDisabledWithoutSourceCapability() = runTest {
        val repository = FakeForumSearchRepository()
        val holder = createHolder(
            repository = repository,
            suggestions = true,
            sourceSupportsSuggestions = false,
        )

        assertFalse(holder.state.value.supportsSuggestions)

        holder.onEvent(Event.QueryChanged("kotlin"))
        advance(SearchStateHolder.SEARCH_DEBOUNCE_MILLIS)

        assertTrue(repository.suggestCalls.isEmpty())
        assertTrue(holder.state.value.suggestions.isEmpty())
    }

    private fun TestScope.createHolder(
        repository: FakeForumSearchRepository = FakeForumSearchRepository(),
        channelId: String? = null,
        channelName: String? = null,
        initialQuery: String = "",
        suggestions: Boolean = false,
        sourceSupportsSuggestions: Boolean = true,
    ): SearchStateHolder {
        val dependencies = SearchDependencies(
            sourceId = TEST_SOURCE_ID,
            repository = repository,
            channelId = channelId,
            channelName = channelName,
            initialQuery = initialQuery,
            getSearchSuggestions = if (suggestions) {
                GetSearchSuggestionsUseCase(repository)
            } else {
                null
            },
            sourceRepository = if (suggestions) {
                FakeSourceRepository(testSource(sourceSupportsSuggestions))
            } else {
                null
            },
        )
        return SearchStateHolder(dependencies, scope = backgroundScope)
    }

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }
}
