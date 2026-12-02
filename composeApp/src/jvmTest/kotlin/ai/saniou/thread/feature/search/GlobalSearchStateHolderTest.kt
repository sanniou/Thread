package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.feature.search.GlobalSearchContract.Effect
import ai.saniou.thread.feature.search.GlobalSearchContract.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GlobalSearchStateHolderTest {

    private val allTypes = GlobalSearchType.entries.toSet()

    private fun result(id: String = "topic-1") = GlobalSearchResult(
        type = GlobalSearchType.TOPIC,
        id = id,
        sourceId = "tieba",
        sourceName = "Tieba",
        title = "title",
        snippet = "snippet",
        publishedAtEpochMillis = 1L,
    )

    @Test
    fun restoresThePersistedSessionAndSearchesImmediately() = runTest {
        val harness = GlobalSearchHarness(
            backgroundScope,
            session = WorkspaceSession(globalSearchQuery = "kotlin"),
        )

        runCurrent()

        assertEquals("kotlin", harness.state.query)
        assertEquals(listOf("kotlin" to allTypes), harness.searches)
    }

    @Test
    fun persistedSessionTimestampUsesTheInjectedClock() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()

        assertEquals(
            GLOBAL_SEARCH_NOW,
            harness.workspace.session.value.updatedAtEpochMillis,
        )
    }

    @Test
    fun aRestoredSmartCollectionDoesNotTriggerALocalSearch() = runTest {
        val harness = GlobalSearchHarness(
            backgroundScope,
            session = WorkspaceSession(
                globalSearchQuery = "android",
                activeSmartCollectionId = "collection-1",
            ),
        )
        harness.collections.collections.value = listOf(testSearchCollection("collection-1"))

        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals("collection-1", harness.state.activeCollectionId)
        assertTrue(harness.searches.isEmpty())
    }

    @Test
    fun aRestoredCollectionThatNoLongerExistsIsDropped() = runTest {
        val harness = GlobalSearchHarness(
            backgroundScope,
            session = WorkspaceSession(
                globalSearchQuery = "android",
                activeSmartCollectionId = "deleted",
            ),
        )

        runCurrent()

        assertNull(harness.state.activeCollectionId)
    }

    @Test
    fun querySearchesOnlyAfterDebounce() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()
        assertTrue(harness.searches.isEmpty())

        advanceTimeBy(GlobalSearchStateHolder.SEARCH_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(harness.searches.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("kotlin" to allTypes), harness.searches)
    }

    @Test
    fun aShortQueryNeverSearches() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("k"))
        advanceTimeBy(1_000)
        runCurrent()

        assertTrue(harness.searches.isEmpty())
        assertNull(harness.state.response)
        assertFalse(harness.state.isSearching)
    }

    @Test
    fun typeToggleSearchesImmediatelyWithTheUpdatedTypes() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()
        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        runCurrent()

        harness.holder.onEvent(Event.TypeToggled(GlobalSearchType.COMMENT))
        runCurrent()

        assertEquals(2, harness.searches.size)
        assertEquals("kotlin" to (allTypes - GlobalSearchType.COMMENT), harness.searches[1])
    }

    @Test
    fun clearCancelsAPendingSearchAndResetsTheForm() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.collections.collections.value = listOf(testSearchCollection("collection-1"))
        runCurrent()
        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()

        harness.holder.onEvent(Event.Clear)
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        assertTrue(harness.searches.isEmpty())
        assertEquals("", harness.state.query)
        assertEquals(allTypes, harness.state.selectedTypes)
        assertEquals(listOf("collection-1"), harness.state.smartCollections.map { it.id })
        assertEquals("", harness.workspace.updates.last().globalSearchQuery)
    }

    @Test
    fun applyingACollectionUsesItsQueryAndSkipsLocalSearch() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.collections.collections.value =
            listOf(testSearchCollection("collection-1", query = "android"))
        runCurrent()

        harness.holder.onEvent(Event.ApplyCollection("collection-1"))
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals("collection-1", harness.state.activeCollectionId)
        assertEquals("android", harness.state.query)
        assertTrue(harness.searches.isEmpty())
        assertEquals("collection-1", harness.workspace.updates.last().activeSmartCollectionId)
    }

    @Test
    fun applyingAnUnknownCollectionIsIgnored() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()

        harness.holder.onEvent(Event.ApplyCollection("missing"))
        runCurrent()

        assertNull(harness.state.activeCollectionId)
        assertEquals("", harness.state.query)
    }

    @Test
    fun clearingTheCollectionResumesFreeTextSearch() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.collections.collections.value =
            listOf(testSearchCollection("collection-1", query = "android"))
        runCurrent()
        harness.holder.onEvent(Event.ApplyCollection("collection-1"))
        runCurrent()

        harness.holder.onEvent(Event.ApplyCollection(null))
        runCurrent()

        assertEquals(listOf("android" to allTypes), harness.searches)
    }

    @Test
    fun suggestionsStartOnlyAfterTheirDebounceAndMergePerSource() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.suggestionHandler = { sourceId, _ ->
            if (sourceId == "src-a") {
                Result.success(
                    listOf(
                        testSuggestion("a1"),
                        testSuggestion("a2"),
                        testSuggestion("a3"),
                        testSuggestion("a4"),
                    ),
                )
            } else {
                Result.success(listOf(testSuggestion("a2", sourceId = "src-b"), testSuggestion("b1", sourceId = "src-b")))
            }
        }
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(harness.suggestionCalls.isEmpty())

        advanceTimeBy(1)
        runCurrent()

        assertEquals(
            listOf("src-a" to "kotlin", "src-b" to "kotlin"),
            harness.suggestionCalls,
        )
        assertEquals(
            listOf("a1", "a2", "a3", "b1"),
            harness.state.suggestions.map { it.text },
        )
    }

    @Test
    fun suggestionFailureNeverBlocksLocalSearch() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.suggestionHandler = { _, _ -> Result.failure(IllegalStateException("offline")) }
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals(1, harness.searches.size)
        assertTrue(harness.state.suggestions.isEmpty())
        assertNull(harness.state.message)
    }

    @Test
    fun aNewQueryCancelsAnInFlightSuggestionRequest() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        val gate = CompletableDeferred<Result<List<SearchSuggestion>>>()
        harness.suggestionHandler = { _, _ -> gate.await() }
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SUGGESTION_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals(listOf("src-a" to "kotlin"), harness.suggestionCalls)

        harness.holder.onEvent(Event.QueryChanged("kotlin2"))
        runCurrent()
        gate.complete(Result.success(listOf(testSuggestion("late"))))
        runCurrent()

        assertTrue(harness.state.suggestions.isEmpty())
        assertEquals("kotlin2", harness.state.query)
    }

    @Test
    fun searchFailureUsesTheResolvedFallbackMessage() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.searchFailure = IllegalStateException()
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals(SEARCH_FAILED_MESSAGE, harness.state.message)
        assertFalse(harness.state.isSearching)
    }

    @Test
    fun openingAResultEmitsAnEffect() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()
        val result = result()

        harness.holder.open(result)
        runCurrent()

        assertEquals(Effect.OpenResult(result), harness.holder.effects.first())
    }

    @Test
    fun openingASuggestionEmitsASourceSearchEffect() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()

        harness.holder.onEvent(Event.OpenRemoteSearch(testSuggestion("kotlin", sourceId = "tieba")))
        runCurrent()

        assertEquals(
            Effect.OpenSourceSearch(sourceId = "tieba", query = "kotlin"),
            harness.holder.effects.first(),
        )
    }

    @Test
    fun collectionPagingFollowsTheActiveCollection() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.collections.collections.value = listOf(testSearchCollection("collection-1"))
        runCurrent()
        val paging = harness.state.collectionResults
        backgroundScope.launch { paging.collect { } }
        runCurrent()

        harness.holder.onEvent(Event.ApplyCollection("collection-1"))
        runCurrent()
        advanceTimeBy(1)
        runCurrent()

        assertTrue("collection-1" in harness.collections.resolvedIds)
        // The active collection swaps the pager inside the state flow; the flow itself is stable.
        assertSame(paging, harness.state.collectionResults)
    }

    @Test
    fun initialStateCarriesTheCollectionPagingFlow() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.collections.collections.value = listOf(testSearchCollection("collection-1"))
        runCurrent()
        harness.holder.onEvent(Event.ApplyCollection("collection-1"))
        runCurrent()

        // The paging flow is one field of the state snapshot, not a parallel holder property.
        val paging = harness.state.collectionResults
        backgroundScope.launch { paging.collect { } }
        runCurrent()
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf("collection-1"), harness.collections.resolvedIds)
    }

    @Test
    fun unrelatedStateChangesKeepTheCollectionFlowIdentity() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()
        val paging = harness.state.collectionResults

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()

        assertSame(paging, harness.state.collectionResults)
    }

    @Test
    fun retrySearchesTheCurrentQueryImmediately() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        runCurrent()
        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()

        harness.holder.onEvent(Event.Retry)
        runCurrent()

        assertEquals(listOf("kotlin" to allTypes), harness.searches)
    }

    @Test
    fun messageShownClearsTheFailureBanner() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.searchFailure = IllegalStateException("boom")
        runCurrent()
        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        runCurrent()
        assertEquals("boom", harness.state.message)

        harness.holder.onEvent(Event.MessageShown)

        assertNull(harness.state.message)
    }

    @Test
    fun queryChangePersistsTheClearedCollectionSelection() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.collections.collections.value = listOf(testSearchCollection("collection-1"))
        runCurrent()
        harness.holder.onEvent(Event.ApplyCollection("collection-1"))
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        runCurrent()

        assertNull(harness.workspace.updates.last().activeSmartCollectionId)
        assertEquals("kotlin", harness.workspace.updates.last().globalSearchQuery)
    }

    @Test
    fun searchResultsReplaceThePreviousResponse() = runTest {
        val harness = GlobalSearchHarness(backgroundScope)
        harness.searchHandler = { query, _ ->
            GlobalSearchResponse(
                query = query,
                results = listOf(result()),
                topicCount = 1,
                commentCount = 0,
                articleCount = 0,
            )
        }
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("kotlin"))
        advanceTimeBy(GlobalSearchStateHolder.SEARCH_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals("kotlin", harness.state.response?.query)
        assertEquals(1, harness.state.response?.results?.size)
    }
}
