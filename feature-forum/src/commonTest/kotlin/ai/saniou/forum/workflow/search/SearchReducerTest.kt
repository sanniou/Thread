package ai.saniou.forum.workflow.search

import ai.saniou.forum.workflow.search.SearchContract.SearchType
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SearchReducerTest {

    private val threadPager = flowOf(PagingData.empty<Topic>())
    private val replyPager = flowOf(PagingData.empty<Comment>())
    private val channelPager = flowOf(PagingData.empty<Channel>())
    private val userPager = flowOf(PagingData.empty<Author>())

    @Test
    fun queryChangeUpdatesQueryAndResetsConsumedSuggestion() {
        val state = SearchUiState(query = "old", consumedSuggestionQuery = "old")

        val reduced = SearchReducer.reduce(state, SearchAction.QueryChanged("kotlin"))

        assertEquals("kotlin", reduced.query)
        assertNull(reduced.consumedSuggestionQuery)
    }

    @Test
    fun typeChangeUpdatesTypeAndResetsConsumedSuggestion() {
        val state = SearchUiState(query = "kotlin", consumedSuggestionQuery = "kotlin")

        val reduced = SearchReducer.reduce(state, SearchAction.TypeChanged(SearchType.REPLY))

        assertEquals(SearchType.REPLY, reduced.searchType)
        assertNull(reduced.consumedSuggestionQuery)
        assertEquals("kotlin", reduced.query)
    }

    @Test
    fun typeChangeIsIgnoredWhenChannelScoped() {
        val state = SearchUiState(searchType = SearchType.THREAD, isChannelScoped = true)

        val reduced = SearchReducer.reduce(state, SearchAction.TypeChanged(SearchType.USER))

        assertSame(state, reduced)
    }

    @Test
    fun clearQueryEmptiesQuerySuggestionsAndEveryPager() {
        val state = SearchUiState(
            query = "kotlin",
            searchType = SearchType.REPLY,
            threadPagingData = threadPager,
            replyPagingData = replyPager,
            channelPagingData = channelPager,
            userPagingData = userPager,
            suggestions = listOf(testSuggestion("kotlin")),
            consumedSuggestionQuery = "kotlin",
        )

        val reduced = SearchReducer.reduce(state, SearchAction.ClearQuery)

        assertEquals("", reduced.query)
        assertEquals(SearchType.REPLY, reduced.searchType)
        assertTrue(reduced.suggestions.isEmpty())
        assertNull(reduced.consumedSuggestionQuery)
        assertSame(emptyFlow<PagingData<Topic>>(), reduced.threadPagingData)
        assertSame(emptyFlow<PagingData<Comment>>(), reduced.replyPagingData)
        assertSame(emptyFlow<PagingData<Channel>>(), reduced.channelPagingData)
        assertSame(emptyFlow<PagingData<Author>>(), reduced.userPagingData)
    }

    @Test
    fun suggestionAppliedSetsQueryHidesSuggestionsAndConsumesKeyword() {
        val state = SearchUiState(
            query = "kot",
            suggestions = listOf(testSuggestion("kotlin")),
        )

        val reduced = SearchReducer.reduce(
            state,
            SearchAction.SuggestionApplied(testSuggestion("  kotlin  ")),
        )

        assertEquals("  kotlin  ", reduced.query)
        assertTrue(reduced.suggestions.isEmpty())
        assertEquals("kotlin", reduced.consumedSuggestionQuery)
    }

    @Test
    fun suggestionsForCurrentQueryReplaceTheList() {
        val state = SearchUiState(query = "kotlin")

        val reduced = SearchReducer.reduce(
            state,
            SearchAction.SuggestionsLoaded(
                keyword = "kotlin",
                suggestions = listOf(testSuggestion("kotlin coroutines")),
            ),
        )

        assertEquals(listOf("kotlin coroutines"), reduced.suggestions.map { it.text })
    }

    @Test
    fun suggestionsAreCappedAtEight() {
        val state = SearchUiState(query = "kotlin")

        val reduced = SearchReducer.reduce(
            state,
            SearchAction.SuggestionsLoaded(
                keyword = "kotlin",
                suggestions = (1..12).map { testSuggestion("suggestion-$it") },
            ),
        )

        assertEquals(SearchReducer.MAX_SUGGESTIONS, reduced.suggestions.size)
        assertEquals("suggestion-1", reduced.suggestions.first().text)
    }

    @Test
    fun staleSuggestionResultDoesNotOverwriteNewerQuery() {
        val state = SearchUiState(
            query = "new",
            suggestions = listOf(testSuggestion("new suggestion")),
        )

        val reduced = SearchReducer.reduce(
            state,
            SearchAction.SuggestionsLoaded(
                keyword = "old",
                suggestions = listOf(testSuggestion("stale")),
            ),
        )

        assertSame(state, reduced)
    }

    @Test
    fun suggestionFailureClearsTheList() {
        val state = SearchUiState(
            query = "kotlin",
            suggestions = listOf(testSuggestion("kotlin")),
        )

        val reduced = SearchReducer.reduce(state, SearchAction.SuggestionsFailed)

        assertTrue(reduced.suggestions.isEmpty())
    }

    @Test
    fun resultsReplaceOnlyTheirOwnPager() {
        val state = SearchUiState()
        val newThread = flowOf(PagingData.empty<Topic>())
        val newReply = flowOf(PagingData.empty<Comment>())
        val newChannel = flowOf(PagingData.empty<Channel>())
        val newUser = flowOf(PagingData.empty<Author>())

        val withThreads = SearchReducer.reduce(
            state,
            SearchAction.ResultsLoaded(SearchResults.Threads(newThread)),
        )
        assertSame(newThread, withThreads.threadPagingData)
        assertSame(state.replyPagingData, withThreads.replyPagingData)

        val withReplies = SearchReducer.reduce(
            withThreads,
            SearchAction.ResultsLoaded(SearchResults.Replies(newReply)),
        )
        assertSame(newReply, withReplies.replyPagingData)
        assertSame(newThread, withReplies.threadPagingData)

        val withChannels = SearchReducer.reduce(
            withReplies,
            SearchAction.ResultsLoaded(SearchResults.Channels(newChannel)),
        )
        assertSame(newChannel, withChannels.channelPagingData)
        assertSame(newReply, withChannels.replyPagingData)

        val withUsers = SearchReducer.reduce(
            withChannels,
            SearchAction.ResultsLoaded(SearchResults.Users(newUser)),
        )
        assertSame(newUser, withUsers.userPagingData)
        assertSame(newChannel, withUsers.channelPagingData)
    }

    @Test
    fun channelScopedThreadResultsForceThreadType() {
        val state = SearchUiState(searchType = SearchType.USER, isChannelScoped = true)
        val pager = flowOf(PagingData.empty<Topic>())

        val reduced = SearchReducer.reduce(
            state,
            SearchAction.ResultsLoaded(SearchResults.Threads(pager)),
        )

        assertEquals(SearchType.THREAD, reduced.searchType)
        assertSame(pager, reduced.threadPagingData)
    }
}
