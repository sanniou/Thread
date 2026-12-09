package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.paging.PageToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchStoreTest {

    @Test
    fun startLoadsTheInitialQueryAndRecentTerms() = runTest {
        val dependencies = RecordingSearchDependencies(
            searchResult = Result.success(
                SearchPageData(topics = listOf(searchTopic("1"))),
            ),
        )
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "kotlin", submittedQuery = "kotlin"),
        )

        store.start()
        advanceUntilIdle()

        assertEquals(listOf("kotlin"), dependencies.searches.map { it.query })
        assertEquals(1, store.state.value.topics.size)
        assertEquals(SearchPhase.Ready, store.state.value.phase)
        assertEquals(listOf("compose"), store.state.value.recentSearches)
    }

    @Test
    fun suggestionsAreDebouncedAndOnlyTheLastKeystrokeFires() = runTest {
        val dependencies = RecordingSearchDependencies()
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "kotlin", submittedQuery = "kotlin"),
        )
        store.start()
        advanceUntilIdle()
        dependencies.suggestQueries.clear()

        store.dispatch(SearchEvent.QueryChanged("k"))
        advanceTimeBy(100)
        store.dispatch(SearchEvent.QueryChanged("ko"))
        advanceTimeBy(100)
        assertTrue(dependencies.suggestQueries.isEmpty())

        advanceTimeBy(200)
        assertEquals(listOf("ko"), dependencies.suggestQueries)
        assertEquals(listOf("ko"), store.state.value.suggestions.map { it.text })
    }

    @Test
    fun anInFlightPageCannotOverwriteANewerSubmit() = runTest {
        val dependencies = GatedSearchDependencies()
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "old", submittedQuery = "old"),
        )
        store.start()
        runCurrent()

        store.dispatch(SearchEvent.QueryChanged("new"))
        store.dispatch(SearchEvent.Submit)
        runCurrent()

        dependencies.gate("new").complete(
            Result.success(SearchPageData(topics = listOf(searchTopic("new", title = "新结果")))),
        )
        advanceUntilIdle()
        // The old read lands after the newer one; generation gating must drop it.
        dependencies.gate("old").complete(
            Result.success(SearchPageData(topics = listOf(searchTopic("old", title = "旧结果")))),
        )
        advanceUntilIdle()

        assertEquals(listOf("新结果"), store.state.value.topics.map { it.title })
    }

    @Test
    fun clearingTheFieldDropsAnInFlightPage() = runTest {
        val dependencies = GatedSearchDependencies()
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "old", submittedQuery = "old"),
        )
        store.start()
        runCurrent()

        store.dispatch(SearchEvent.QueryChanged(""))
        dependencies.gate("old").complete(
            Result.success(SearchPageData(topics = listOf(searchTopic("old")))),
        )
        advanceUntilIdle()

        assertTrue(store.state.value.topics.isEmpty())
        assertEquals(SearchPhase.Idle, store.state.value.phase)
    }

    @Test
    fun stopCancelsPendingSuggestionWork() = runTest {
        val dependencies = RecordingSearchDependencies()
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "kotlin", submittedQuery = "kotlin"),
        )
        store.start()
        advanceUntilIdle()
        dependencies.suggestQueries.clear()

        store.dispatch(SearchEvent.QueryChanged("ko"))
        store.stop()
        advanceTimeBy(1_000)

        assertTrue(dependencies.suggestQueries.isEmpty())
    }
    @Test
    fun localCacheCapabilityComesFromTheWiringNotFromASource() = runTest {
        val dependencies = RecordingSearchDependencies(localSearch = true)
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "kotlin", submittedQuery = "kotlin"),
        )

        store.start()
        advanceUntilIdle()

        assertTrue(store.state.value.hasLocalCapability)
        assertTrue(SearchMode.Local in store.state.value.availableModes)
    }

    @Test
    fun aWiringWithoutACacheNeverOffersLocalMode() = runTest {
        val dependencies = RecordingSearchDependencies(localSearch = false)
        val store = SearchStore(
            dependencies = dependencies,
            scope = this,
            initialState = SearchState(query = "kotlin", submittedQuery = "kotlin"),
        )

        store.start()
        advanceUntilIdle()

        assertTrue(!store.state.value.hasLocalCapability)
        assertTrue(SearchMode.Local !in store.state.value.availableModes)
    }
}

private class RecordingSearchDependencies(
    var searchResult: Result<SearchPageData> = Result.success(SearchPageData()),
    private val localSearch: Boolean = false,
) : SearchDependencies {
    val searches = mutableListOf<SearchRequest>()
    val suggestQueries = mutableListOf<String>()
    var recentCalls: Int = 0

    override suspend fun sources(): List<SearchSource> = searchFixtureSources

    override suspend fun search(request: SearchRequest): Result<SearchPageData> {
        searches += request
        return searchResult
    }

    override suspend fun hasLocalSearch(): Boolean = localSearch

    override suspend fun recent(sourceId: String?): Result<List<String>> {
        recentCalls += 1
        return Result.success(listOf("compose"))
    }

    override suspend fun suggest(
        sourceId: String?,
        query: String,
    ): Result<List<SearchSuggestion>> {
        suggestQueries += query
        return Result.success(listOf(SearchSuggestion(query, "nmb", "A岛")))
    }
}

private class GatedSearchDependencies : SearchDependencies {
    private val gates = mutableMapOf<String, CompletableDeferred<Result<SearchPageData>>>()

    fun gate(query: String): CompletableDeferred<Result<SearchPageData>> =
        gates.getOrPut(query) { CompletableDeferred() }

    override suspend fun sources(): List<SearchSource> = searchFixtureSources

    override suspend fun search(request: SearchRequest): Result<SearchPageData> =
        gate(request.query).await()

    override suspend fun recent(sourceId: String?): Result<List<String>> =
        Result.success(emptyList())
}
