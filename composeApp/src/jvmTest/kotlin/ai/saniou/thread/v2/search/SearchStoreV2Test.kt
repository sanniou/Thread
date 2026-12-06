package ai.saniou.thread.v2.search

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
class SearchStoreV2Test {

    @Test
    fun startLoadsTheInitialQueryAndRecentTerms() = runTest {
        val dependencies = RecordingSearchDependencies(
            searchResult = Result.success(
                SearchPageV2Data(topics = listOf(searchTopic("1"))),
            ),
        )
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "kotlin", submittedQuery = "kotlin"),
        )

        store.start()
        advanceUntilIdle()

        assertEquals(listOf("kotlin"), dependencies.searches.map { it.query })
        assertEquals(1, store.state.value.topics.size)
        assertEquals(SearchPhaseV2.Ready, store.state.value.phase)
        assertEquals(listOf("compose"), store.state.value.recentSearches)
    }

    @Test
    fun suggestionsAreDebouncedAndOnlyTheLastKeystrokeFires() = runTest {
        val dependencies = RecordingSearchDependencies()
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "kotlin", submittedQuery = "kotlin"),
        )
        store.start()
        advanceUntilIdle()
        dependencies.suggestQueries.clear()

        store.dispatch(SearchEventV2.QueryChanged("k"))
        advanceTimeBy(100)
        store.dispatch(SearchEventV2.QueryChanged("ko"))
        advanceTimeBy(100)
        assertTrue(dependencies.suggestQueries.isEmpty())

        advanceTimeBy(200)
        assertEquals(listOf("ko"), dependencies.suggestQueries)
        assertEquals(listOf("ko"), store.state.value.suggestions.map { it.text })
    }

    @Test
    fun anInFlightPageCannotOverwriteANewerSubmit() = runTest {
        val dependencies = GatedSearchDependencies()
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "old", submittedQuery = "old"),
        )
        store.start()
        runCurrent()

        store.dispatch(SearchEventV2.QueryChanged("new"))
        store.dispatch(SearchEventV2.Submit)
        runCurrent()

        dependencies.gate("new").complete(
            Result.success(SearchPageV2Data(topics = listOf(searchTopic("new", title = "新结果")))),
        )
        advanceUntilIdle()
        // The old read lands after the newer one; generation gating must drop it.
        dependencies.gate("old").complete(
            Result.success(SearchPageV2Data(topics = listOf(searchTopic("old", title = "旧结果")))),
        )
        advanceUntilIdle()

        assertEquals(listOf("新结果"), store.state.value.topics.map { it.title })
    }

    @Test
    fun clearingTheFieldDropsAnInFlightPage() = runTest {
        val dependencies = GatedSearchDependencies()
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "old", submittedQuery = "old"),
        )
        store.start()
        runCurrent()

        store.dispatch(SearchEventV2.QueryChanged(""))
        dependencies.gate("old").complete(
            Result.success(SearchPageV2Data(topics = listOf(searchTopic("old")))),
        )
        advanceUntilIdle()

        assertTrue(store.state.value.topics.isEmpty())
        assertEquals(SearchPhaseV2.Idle, store.state.value.phase)
    }

    @Test
    fun stopCancelsPendingSuggestionWork() = runTest {
        val dependencies = RecordingSearchDependencies()
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "kotlin", submittedQuery = "kotlin"),
        )
        store.start()
        advanceUntilIdle()
        dependencies.suggestQueries.clear()

        store.dispatch(SearchEventV2.QueryChanged("ko"))
        store.stop()
        advanceTimeBy(1_000)

        assertTrue(dependencies.suggestQueries.isEmpty())
    }
    @Test
    fun localCacheCapabilityComesFromTheWiringNotFromASource() = runTest {
        val dependencies = RecordingSearchDependencies(localSearch = true)
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "kotlin", submittedQuery = "kotlin"),
        )

        store.start()
        advanceUntilIdle()

        assertTrue(store.state.value.hasLocalCapability)
        assertTrue(SearchMode.Local in store.state.value.availableModes)
    }

    @Test
    fun aWiringWithoutACacheNeverOffersLocalMode() = runTest {
        val dependencies = RecordingSearchDependencies(localSearch = false)
        val store = SearchStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = SearchStateV2(query = "kotlin", submittedQuery = "kotlin"),
        )

        store.start()
        advanceUntilIdle()

        assertTrue(!store.state.value.hasLocalCapability)
        assertTrue(SearchMode.Local !in store.state.value.availableModes)
    }
}

private class RecordingSearchDependencies(
    var searchResult: Result<SearchPageV2Data> = Result.success(SearchPageV2Data()),
    private val localSearch: Boolean = false,
) : SearchDependenciesV2 {
    val searches = mutableListOf<SearchRequestV2>()
    val suggestQueries = mutableListOf<String>()
    var recentCalls: Int = 0

    override suspend fun sources(): List<SearchSourceV2> = searchFixtureSources

    override suspend fun search(request: SearchRequestV2): Result<SearchPageV2Data> {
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
    ): Result<List<SearchSuggestionV2>> {
        suggestQueries += query
        return Result.success(listOf(SearchSuggestionV2(query, "nmb", "A岛")))
    }
}

private class GatedSearchDependencies : SearchDependenciesV2 {
    private val gates = mutableMapOf<String, CompletableDeferred<Result<SearchPageV2Data>>>()

    fun gate(query: String): CompletableDeferred<Result<SearchPageV2Data>> =
        gates.getOrPut(query) { CompletableDeferred() }

    override suspend fun sources(): List<SearchSourceV2> = searchFixtureSources

    override suspend fun search(request: SearchRequestV2): Result<SearchPageV2Data> =
        gate(request.query).await()

    override suspend fun recent(sourceId: String?): Result<List<String>> =
        Result.success(emptyList())
}
