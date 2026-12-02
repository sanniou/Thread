package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GlobalSearchReducerTest {

    private val initial = GlobalSearchUiState()

    private fun response(query: String = "kotlin") = GlobalSearchResponse(
        query = query,
        results = emptyList(),
        topicCount = 1,
        commentCount = 0,
        articleCount = 0,
    )

    @Test
    fun queryChangeClearsMessageAndActiveCollection() {
        val state = initial.copy(
            message = "old",
            activeCollectionId = "collection-1",
        )

        val changed = GlobalSearchReducer.reduce(state, GlobalSearchAction.QueryChanged("kotlin"))

        assertEquals("kotlin", changed.query)
        assertNull(changed.message)
        assertNull(changed.activeCollectionId)
    }

    @Test
    fun queryIsTruncatedToMaxLength() {
        val changed = GlobalSearchReducer.reduce(
            initial,
            GlobalSearchAction.QueryChanged("x".repeat(GlobalSearchReducer.MAX_QUERY_LENGTH + 50)),
        )

        assertEquals(GlobalSearchReducer.MAX_QUERY_LENGTH, changed.query.length)
    }

    @Test
    fun typeToggleAddsAndRemovesTheType() {
        val removed = GlobalSearchReducer.reduce(
            initial,
            GlobalSearchAction.TypeToggled(GlobalSearchType.COMMENT),
        )
        val restored = GlobalSearchReducer.reduce(
            removed,
            GlobalSearchAction.TypeToggled(GlobalSearchType.COMMENT),
        )

        assertTrue(GlobalSearchType.COMMENT !in removed.selectedTypes)
        assertTrue(GlobalSearchType.COMMENT in restored.selectedTypes)
        assertEquals(GlobalSearchType.entries.toSet(), restored.selectedTypes)
    }

    @Test
    fun clearResetsTheFormButKeepsCollectionsAndCapability() {
        val loaded = initial.copy(
            query = "kotlin",
            message = "old",
            response = response(),
            activeCollectionId = "collection-1",
            suggestions = listOf(testSuggestion("kotlin")),
            smartCollections = listOf(testSearchCollection("collection-1")),
            supportsSuggestions = true,
        )

        val cleared = GlobalSearchReducer.reduce(loaded, GlobalSearchAction.Cleared)

        assertEquals("", cleared.query)
        assertEquals(GlobalSearchType.entries.toSet(), cleared.selectedTypes)
        assertNull(cleared.response)
        assertNull(cleared.activeCollectionId)
        assertNull(cleared.message)
        assertTrue(cleared.suggestions.isEmpty())
        assertEquals(listOf("collection-1"), cleared.smartCollections.map { it.id })
        assertTrue(cleared.supportsSuggestions)
    }

    @Test
    fun collectionsLoadedDropsAnActiveCollectionThatDisappeared() {
        val state = initial.copy(activeCollectionId = "deleted")

        val loaded = GlobalSearchReducer.reduce(
            state,
            GlobalSearchAction.CollectionsLoaded(listOf(testSearchCollection("collection-1"))),
        )

        assertNull(loaded.activeCollectionId)
        assertEquals(listOf("collection-1"), loaded.smartCollections.map { it.id })
    }

    @Test
    fun collectionsLoadedKeepsAnExistingActiveCollection() {
        val state = initial.copy(activeCollectionId = "collection-1")

        val loaded = GlobalSearchReducer.reduce(
            state,
            GlobalSearchAction.CollectionsLoaded(listOf(testSearchCollection("collection-1"))),
        )

        assertEquals("collection-1", loaded.activeCollectionId)
    }

    @Test
    fun applyingCollectionUsesItsRulesQueryAndClearsResults() {
        val state = initial.copy(
            query = "old",
            response = response("old"),
            isSearching = true,
            message = "old",
            suggestions = listOf(testSuggestion("old")),
        )
        val collection = testSearchCollection("collection-1", query = "android")

        val applied = GlobalSearchReducer.reduce(
            state,
            GlobalSearchAction.CollectionApplied("collection-1", collection),
        )

        assertEquals("collection-1", applied.activeCollectionId)
        assertEquals("android", applied.query)
        assertEquals(false, applied.isSearching)
        assertNull(applied.response)
        assertNull(applied.message)
        assertTrue(applied.suggestions.isEmpty())
    }

    @Test
    fun clearingCollectionDropsOnlyTheResponseAndSelection() {
        val state = initial.copy(
            query = "android",
            response = response("android"),
            activeCollectionId = "collection-1",
        )

        val cleared = GlobalSearchReducer.reduce(state, GlobalSearchAction.CollectionCleared)

        assertNull(cleared.activeCollectionId)
        assertNull(cleared.response)
        assertEquals("android", cleared.query)
    }

    @Test
    fun searchLifecycleSetsAndClearsTheWorkingFlag() {
        val started = GlobalSearchReducer.reduce(initial, GlobalSearchAction.SearchStarted)
        val succeeded = GlobalSearchReducer.reduce(
            started,
            GlobalSearchAction.SearchSucceeded(response()),
        )

        assertTrue(started.isSearching)
        assertEquals(false, succeeded.isSearching)
        assertEquals("kotlin", succeeded.response?.query)
    }

    @Test
    fun searchFailureStopsWorkingAndShowsTheMessage() {
        val failed = GlobalSearchReducer.reduce(
            initial.copy(isSearching = true),
            GlobalSearchAction.SearchFailed(SEARCH_FAILED_MESSAGE),
        )

        assertEquals(false, failed.isSearching)
        assertEquals(SEARCH_FAILED_MESSAGE, failed.message)
    }

    @Test
    fun searchClearedDropsTheResponseButKeepsTheMessage() {
        val cleared = GlobalSearchReducer.reduce(
            initial.copy(response = response(), isSearching = true, message = "notice"),
            GlobalSearchAction.SearchCleared,
        )

        assertNull(cleared.response)
        assertEquals(false, cleared.isSearching)
        assertEquals("notice", cleared.message)
    }

    @Test
    fun suggestionsAreDeduplicatedAndCapped() {
        val suggestions = buildList {
            repeat(GlobalSearchReducer.MAX_SUGGESTIONS + 3) { index ->
                add(testSuggestion("keyword-$index"))
            }
            add(testSuggestion("keyword-0"))
        }

        val loaded = GlobalSearchReducer.reduce(
            initial.copy(query = "kotlin"),
            GlobalSearchAction.SuggestionsLoaded("kotlin", suggestions),
        )

        assertEquals(GlobalSearchReducer.MAX_SUGGESTIONS, loaded.suggestions.size)
        assertEquals(
            loaded.suggestions.size,
            loaded.suggestions.distinctBy { it.text to it.isForum }.size,
        )
    }

    @Test
    fun suggestionsFromAStaleKeywordAreIgnored() {
        val loaded = GlobalSearchReducer.reduce(
            initial.copy(query = "kotlin2"),
            GlobalSearchAction.SuggestionsLoaded("kotlin", listOf(testSuggestion("old"))),
        )

        assertTrue(loaded.suggestions.isEmpty())
    }

    @Test
    fun suggestionRowsCanBeCleared() {
        val cleared = GlobalSearchReducer.reduce(
            initial.copy(suggestions = listOf(testSuggestion("kotlin"))),
            GlobalSearchAction.SuggestionsCleared,
        )

        assertTrue(cleared.suggestions.isEmpty())
    }

    @Test
    fun sessionRestoreReplacesQueryAndSelection() {
        val restored = GlobalSearchReducer.reduce(
            initial,
            GlobalSearchAction.SessionRestored("restored", "collection-1"),
        )

        assertEquals("restored", restored.query)
        assertEquals("collection-1", restored.activeCollectionId)
    }

    @Test
    fun collectionPagingReplacementSurvivesClearAndUnrelatedActions() {
        val pager: Flow<PagingData<GlobalSearchResult>> = flowOf(PagingData.empty())

        val installed = GlobalSearchReducer.reduce(
            initial,
            GlobalSearchAction.CollectionPagingChanged(pager),
        )

        assertSame(pager, installed.collectionResults)
        assertSame(
            pager,
            GlobalSearchReducer.reduce(installed, GlobalSearchAction.Cleared).collectionResults,
        )
        assertSame(
            pager,
            GlobalSearchReducer.reduce(installed, GlobalSearchAction.MessageShown).collectionResults,
        )
        assertSame(emptyFlow<PagingData<GlobalSearchResult>>(), initial.collectionResults)
    }

}
