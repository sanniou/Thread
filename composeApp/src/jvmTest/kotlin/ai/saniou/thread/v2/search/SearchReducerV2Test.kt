package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchReducerV2Test {

    private fun loaded(
        topics: List<SearchTopicV2> = emptyList(),
        posts: List<SearchPostV2> = emptyList(),
        users: List<SearchUserV2> = emptyList(),
        channels: List<SearchChannelV2> = emptyList(),
        tags: List<SearchTagV2> = emptyList(),
        issues: List<SearchSourceIssueV2> = emptyList(),
        append: Boolean = false,
        tokens: Map<String, PageToken> = emptyMap(),
        hasMore: Boolean = false,
    ): SearchEventV2.Loaded = SearchEventV2.Loaded(
        append = append,
        topics = topics,
        posts = posts,
        users = users,
        channels = channels,
        tags = tags,
        issues = issues,
        tokens = tokens,
        hasMore = hasMore,
    )

    private val base = SearchStateV2(sources = searchFixtureSources)

    @Test
    fun submitStartsAFirstPageLoadAndClearsOldRows() {
        val old = base.copy(query = "new", submittedQuery = "old", topics = listOf(searchTopic("1")))

        val reduction = SearchReducerV2.reduce(old, SearchEventV2.Submit)

        assertEquals("new", reduction.state.submittedQuery)
        assertEquals(SearchPhaseV2.Loading, reduction.state.phase)
        assertTrue(reduction.state.sourceTokens.isEmpty())
        assertTrue(reduction.state.topics.isEmpty())
        assertEquals(
            listOf(SearchEffectV2.Load("new", null, emptyMap(), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun blankSubmitIsIgnored() {
        val reduction = SearchReducerV2.reduce(base, SearchEventV2.Submit)

        assertEquals(base, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun tabFilterReturnsOnlyThatFamilyAndKeepsCounts() {
        val state = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(
                topics = listOf(searchTopic("1"), searchTopic("2")),
                posts = listOf(searchPost("p1")),
                users = listOf(searchUser("u1")),
                tags = listOf(searchTag("compose")),
            ),
        ).state

        assertEquals(5, state.count(SearchTabV2.All))
        assertEquals(2, state.count(SearchTabV2.Topics))
        assertEquals(1, state.count(SearchTabV2.Posts))
        assertEquals(1, state.count(SearchTabV2.Users))
        assertEquals(1, state.count(SearchTabV2.Tags))

        val posts = SearchReducerV2.reduce(state, SearchEventV2.SelectTab(SearchTabV2.Posts)).state
        assertEquals(SearchTabV2.Posts, posts.tab)
        assertEquals(1, posts.visibleRows.size)
        assertTrue(posts.visibleRows.single() is SearchRowV2.Post)
        assertEquals(-1, posts.selectedIndex)
    }

    @Test
    fun sourceScopeReloadsWhenASearchIsAlreadySubmitted() {
        val state = base.copy(query = "k", submittedQuery = "k", topics = listOf(searchTopic("1")))

        val reduction = SearchReducerV2.reduce(state, SearchEventV2.SelectSource("nmb"))

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertTrue(reduction.state.topics.isEmpty())
        assertEquals(SearchPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(SearchEffectV2.Load("k", "nmb", emptyMap(), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun sourceScopeBeforeSubmitDoesNotLoad() {
        val reduction = SearchReducerV2.reduce(base, SearchEventV2.SelectSource("nmb"))

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun partialFailureKeepsRowsAndReportsOnlyTheBrokenSource() {
        val failed = SearchSourceIssueV2(
            sourceId = "discourse",
            sourceName = "Discourse",
            kind = SearchSourceIssueKindV2.Failed,
            message = "timeout",
        )
        val state = base.copy(query = "k", submittedQuery = "k")

        val next = SearchReducerV2.reduce(
            state,
            loaded(topics = listOf(searchTopic("1")), issues = listOf(failed)),
        ).state

        assertEquals(1, next.topics.size)
        assertEquals(0, next.unsupportedIssues.size)
        // The issue arrives in the same load; the reducer keeps it for the banner.
        assertEquals(listOf(failed), next.issues)
        assertEquals(1, next.failedIssues.size)
        assertNull(next.errorMessage)
        assertNull(next.emptyReason())
    }

    @Test
    fun unsupportedSourceIsReportedWithoutFakeRows() {
        val unsupported = SearchSourceIssueV2(
            sourceId = "tieba",
            sourceName = "贴吧",
            kind = SearchSourceIssueKindV2.Unsupported,
            message = "does not expose grouped search",
        )
        val state = base.copy(query = "k", submittedQuery = "k")

        val next = SearchReducerV2.reduce(
            state,
            loaded(issues = listOf(unsupported)),
        ).state

        assertTrue(next.resultsEmpty)
        assertEquals(1, next.unsupportedIssues.size)
        assertEquals(ThreadEmptyReasonV2.NoContent, next.emptyReason())
    }

    @Test
    fun emptyResultUsesNoContent() {
        val next = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(),
        ).state

        assertTrue(next.resultsEmpty)
        assertEquals(ThreadEmptyReasonV2.NoContent, next.emptyReason())
    }

    @Test
    fun initialFailureSetsErrorAndRetryRepeatsTheSubmit() {
        val failed = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k", phase = SearchPhaseV2.Loading),
            SearchEventV2.LoadFailed("boom"),
        )

        assertEquals("boom", failed.state.errorMessage)
        assertEquals(ThreadEmptyReasonV2.Error, failed.state.emptyReason())

        val retry = SearchReducerV2.reduce(failed.state, SearchEventV2.Retry)
        assertEquals(
            listOf(SearchEffectV2.Load("k", null, emptyMap(), append = false)),
            retry.effects,
        )
    }

    @Test
    fun recentTermsLoadAndClickSubmits() {
        val loadedRecent = SearchReducerV2.reduce(
            base,
            SearchEventV2.RecentLoaded(listOf("compose", "paging")),
        ).state
        assertEquals(listOf("compose", "paging"), loadedRecent.recentSearches)

        val clicked = SearchReducerV2.reduce(
            loadedRecent,
            SearchEventV2.RecentClicked("paging"),
        )
        assertEquals("paging", clicked.state.query)
        assertEquals("paging", clicked.state.submittedQuery)
        assertEquals(
            listOf(SearchEffectV2.Load("paging", null, emptyMap(), append = false)),
            clicked.effects,
        )

        val cleared = SearchReducerV2.reduce(loadedRecent, SearchEventV2.ClearRecent)
        assertEquals(listOf(SearchEffectV2.ClearRecent(null)), cleared.effects)
        assertEquals(
            emptyList<String>(),
            SearchReducerV2.reduce(cleared.state, SearchEventV2.RecentCleared).state.recentSearches,
        )
    }

    @Test
    fun typingRequestsDebouncedSuggestionsAndStaleResponsesAreIgnored() {
        val typing = SearchReducerV2.reduce(
            base.copy(submittedQuery = "kotlin"),
            SearchEventV2.QueryChanged("kot"),
        )
        assertEquals(
            listOf(SearchEffectV2.LoadSuggestions(null, "kot")),
            typing.effects,
        )
        assertTrue(typing.state.isDrafting)

        val accepted = SearchReducerV2.reduce(
            typing.state,
            SearchEventV2.SuggestionsLoaded(
                "kot",
                listOf(SearchSuggestionV2("kotlin", "nmb", "A岛")),
            ),
        ).state
        assertTrue(accepted.showsSuggestions)
        assertEquals(1, accepted.suggestions.size)

        val stale = SearchReducerV2.reduce(
            accepted,
            SearchEventV2.SuggestionsLoaded(
                "paging",
                listOf(SearchSuggestionV2("paging", "nmb", "A岛")),
            ),
        ).state
        assertEquals(listOf("kotlin"), stale.suggestions.map { it.text })

        val applied = SearchReducerV2.reduce(
            accepted,
            SearchEventV2.SuggestionClicked("kotlin"),
        )
        assertEquals("kotlin", applied.state.submittedQuery)
        assertEquals(
            listOf(SearchEffectV2.Load("kotlin", null, emptyMap(), append = false)),
            applied.effects,
        )
    }

    @Test
    fun clearingTheFieldReturnsToIdleAndRemovesRows() {
        val state = base.copy(
            query = "kotlin",
            submittedQuery = "kotlin",
            topics = listOf(searchTopic("1")),
            recentSearches = listOf("kotlin"),
        )

        val next = SearchReducerV2.reduce(state, SearchEventV2.QueryChanged("")).state

        assertEquals("", next.query)
        assertEquals("", next.submittedQuery)
        assertEquals(SearchPhaseV2.Idle, next.phase)
        assertTrue(next.resultsEmpty)
        assertEquals(listOf("kotlin"), next.recentSearches)
    }

    @Test
    fun staleAppendTokenRestartsAtTheFirstPage() {
        val state = base.copy(
            query = "k",
            submittedQuery = "k",
            topics = listOf(searchTopic("1")),
            phase = SearchPhaseV2.LoadingMore,
            sourceTokens = mapOf("nmb" to PageToken("stale")),
            hasMore = true,
        )

        val reduction = SearchReducerV2.reduce(
            state,
            SearchEventV2.LoadFailed("stale token", append = true, staleToken = true),
        )

        assertTrue(reduction.state.topics.isEmpty())
        assertTrue(reduction.state.sourceTokens.isEmpty())
        assertEquals(SearchPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(SearchEffectV2.Load("k", null, emptyMap(), append = false)),
            reduction.effects,
        )
    }

    @Test
    fun lastPageWithoutATokenDoesNotFabricateMore() {
        val state = base.copy(
            query = "k",
            submittedQuery = "k",
            topics = listOf(searchTopic("1")),
            phase = SearchPhaseV2.LoadingMore,
            sourceTokens = mapOf("nmb" to PageToken("last")),
            hasMore = true,
        )

        val loaded = SearchReducerV2.reduce(
            state,
            loaded(topics = listOf(searchTopic("2")), append = true, hasMore = false),
        ).state

        assertEquals(listOf("1", "2"), loaded.topics.map { it.id })
        assertTrue(loaded.sourceTokens.isEmpty())
        assertFalse(loaded.hasMore)
    }

    @Test
    fun pagingAppendsAndDedupesOnTheServerKey() {
        val pageOne = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(
                topics = listOf(searchTopic("1"), searchTopic("2")),
                posts = listOf(searchPost("p1")),
                hasMore = true,
            ),
        ).state
        assertEquals(emptyMap(), pageOne.sourceTokens)
        assertTrue(pageOne.hasMore)

        val loadingMore = SearchReducerV2.reduce(
            pageOne.copy(sourceTokens = mapOf("nmb" to PageToken("2"))),
            SearchEventV2.LoadMore,
        )
        assertEquals(SearchPhaseV2.LoadingMore, loadingMore.state.phase)
        assertEquals(
            listOf(SearchEffectV2.Load("k", null, mapOf("nmb" to PageToken("2")), append = true)),
            loadingMore.effects,
        )

        val pageTwo = SearchReducerV2.reduce(
            loadingMore.state,
            loaded(
                topics = listOf(searchTopic("2"), searchTopic("3")),
                posts = listOf(searchPost("p1"), searchPost("p2")),
                append = true,
                hasMore = false,
            ),
        ).state

        assertEquals(listOf("1", "2", "3"), pageTwo.topics.map { it.id })
        assertEquals(listOf("p1", "p2"), pageTwo.posts.map { it.id })
        assertTrue(pageTwo.sourceTokens.isEmpty())
        assertFalse(pageTwo.hasMore)
    }

    @Test
    fun selectedRowSurvivesAppendingTopicsBeforeIt() {
        val pageOne = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(topics = listOf(searchTopic("1")), posts = listOf(searchPost("p1")), hasMore = true),
        ).state
        // rows: [topic 1, post p1] — move twice to select the post.
        val once = SearchReducerV2.reduce(pageOne, SearchEventV2.MoveSelection(1)).state
        val selected = SearchReducerV2.reduce(once, SearchEventV2.MoveSelection(1)).state
        assertEquals(SearchRowV2.Post(searchPost("p1")), selected.selectedRow)

        val pageTwo = SearchReducerV2.reduce(
            selected,
            loaded(topics = listOf(searchTopic("2")), append = true),
        ).state

        // New topic rows shift the flat index; the selected row stays the post.
        assertEquals(SearchRowV2.Post(searchPost("p1")), pageTwo.selectedRow)
    }

    @Test
    fun keyboardMovesAndActivatesTheSelectedRow() {
        val state = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(topics = listOf(searchTopic("1")), users = listOf(searchUser("u1"))),
        ).state

        val down = SearchReducerV2.reduce(state, SearchEventV2.MoveSelection(1)).state
        assertEquals(0, down.selectedIndex)
        assertEquals(SearchRowV2.Topic(searchTopic("1")), down.selectedRow)

        val last = SearchReducerV2.reduce(down, SearchEventV2.MoveSelection(1)).state
        assertEquals(1, last.selectedIndex)

        val activated = SearchReducerV2.reduce(
            last,
            SearchEventV2.ActivateRow(last.selectedRow!!),
        )
        assertEquals(
            listOf(SearchEffectV2.OpenUser("nmb", "u1")),
            activated.effects,
        )
    }

    @Test
    fun tagActivationStartsATagSearch() {
        val state = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(tags = listOf(searchTag("compose"))),
        ).state

        val reduction = SearchReducerV2.reduce(
            state,
            SearchEventV2.ActivateRow(SearchRowV2.Tag(searchTag("compose"))),
        )

        assertEquals("compose", reduction.state.submittedQuery)
        assertEquals(
            listOf(SearchEffectV2.Load("compose", null, emptyMap(), append = false)),
            reduction.effects,
        )
    }
}
