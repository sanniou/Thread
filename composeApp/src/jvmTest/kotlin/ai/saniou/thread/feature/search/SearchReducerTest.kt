package ai.saniou.thread.feature.search

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchReducerTest {

    private fun loaded(
        topics: List<SearchTopic> = emptyList(),
        posts: List<SearchPost> = emptyList(),
        users: List<SearchUser> = emptyList(),
        channels: List<SearchChannel> = emptyList(),
        tags: List<SearchTag> = emptyList(),
        issues: List<SearchSourceIssue> = emptyList(),
        append: Boolean = false,
        tokens: Map<String, PageToken> = emptyMap(),
        hasMore: Boolean = false,
    ): SearchEvent.Loaded = SearchEvent.Loaded(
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

    private fun loadEffect(
        query: String,
        sourceId: String? = null,
        tokens: Map<String, PageToken> = emptyMap(),
        append: Boolean = false,
    ): SearchEffect.Load = SearchEffect.Load(
        request = SearchRequest(sourceId = sourceId, query = query, tokens = tokens),
        append = append,
    )

    private val base = SearchState(sources = searchFixtureSources)

    @Test
    fun submitStartsAFirstPageLoadAndClearsOldRows() {
        val old = base.copy(query = "new", submittedQuery = "old", topics = listOf(searchTopic("1")))

        val reduction = SearchReducer.reduce(old, SearchEvent.Submit)

        assertEquals("new", reduction.state.submittedQuery)
        assertEquals(SearchPhase.Loading, reduction.state.phase)
        assertTrue(reduction.state.sourceTokens.isEmpty())
        assertTrue(reduction.state.topics.isEmpty())
        assertEquals(
            listOf(loadEffect(query = "new")),
            reduction.effects,
        )
    }

    @Test
    fun blankSubmitIsIgnored() {
        val reduction = SearchReducer.reduce(base, SearchEvent.Submit)

        assertEquals(base, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun tabFilterReturnsOnlyThatFamilyAndKeepsCounts() {
        val state = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(
                topics = listOf(searchTopic("1"), searchTopic("2")),
                posts = listOf(searchPost("p1")),
                users = listOf(searchUser("u1")),
                tags = listOf(searchTag("compose")),
            ),
        ).state

        assertEquals(5, state.count(SearchTab.All))
        assertEquals(2, state.count(SearchTab.Topics))
        assertEquals(1, state.count(SearchTab.Posts))
        assertEquals(1, state.count(SearchTab.Users))
        assertEquals(1, state.count(SearchTab.Tags))

        val posts = SearchReducer.reduce(state, SearchEvent.SelectTab(SearchTab.Posts)).state
        assertEquals(SearchTab.Posts, posts.tab)
        assertEquals(1, posts.visibleRows.size)
        assertTrue(posts.visibleRows.single() is SearchRow.Post)
        assertEquals(-1, posts.selectedIndex)
    }

    @Test
    fun sourceScopeReloadsWhenASearchIsAlreadySubmitted() {
        val state = base.copy(query = "k", submittedQuery = "k", topics = listOf(searchTopic("1")))

        val reduction = SearchReducer.reduce(state, SearchEvent.SelectSource("nmb"))

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertTrue(reduction.state.topics.isEmpty())
        assertEquals(SearchPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(loadEffect(query = "k", sourceId = "nmb")),
            reduction.effects,
        )
    }

    @Test
    fun sourceScopeBeforeSubmitDoesNotLoad() {
        val reduction = SearchReducer.reduce(base, SearchEvent.SelectSource("nmb"))

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun partialFailureKeepsRowsAndReportsOnlyTheBrokenSource() {
        val failed = SearchSourceIssue(
            sourceId = "discourse",
            sourceName = "Discourse",
            kind = SearchSourceIssueKind.Failed,
            message = "timeout",
        )
        val state = base.copy(query = "k", submittedQuery = "k")

        val next = SearchReducer.reduce(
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
        val unsupported = SearchSourceIssue(
            sourceId = "tieba",
            sourceName = "贴吧",
            kind = SearchSourceIssueKind.Unsupported,
            message = "does not expose grouped search",
        )
        val state = base.copy(query = "k", submittedQuery = "k")

        val next = SearchReducer.reduce(
            state,
            loaded(issues = listOf(unsupported)),
        ).state

        assertTrue(next.resultsEmpty)
        assertEquals(1, next.unsupportedIssues.size)
        assertEquals(ThreadEmptyReasonV2.NoContent, next.emptyReason())
    }

    @Test
    fun emptyResultUsesNoContent() {
        val next = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(),
        ).state

        assertTrue(next.resultsEmpty)
        assertEquals(ThreadEmptyReasonV2.NoContent, next.emptyReason())
    }

    @Test
    fun initialFailureSetsErrorAndRetryRepeatsTheSubmit() {
        val failed = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k", phase = SearchPhase.Loading),
            SearchEvent.LoadFailed("boom"),
        )

        assertEquals("boom", failed.state.errorMessage)
        assertEquals(ThreadEmptyReasonV2.Error, failed.state.emptyReason())

        val retry = SearchReducer.reduce(failed.state, SearchEvent.Retry)
        assertEquals(
            listOf(loadEffect(query = "k")),
            retry.effects,
        )
    }

    @Test
    fun recentTermsLoadAndClickSubmits() {
        val loadedRecent = SearchReducer.reduce(
            base,
            SearchEvent.RecentLoaded(listOf("compose", "paging")),
        ).state
        assertEquals(listOf("compose", "paging"), loadedRecent.recentSearches)

        val clicked = SearchReducer.reduce(
            loadedRecent,
            SearchEvent.RecentClicked("paging"),
        )
        assertEquals("paging", clicked.state.query)
        assertEquals("paging", clicked.state.submittedQuery)
        assertEquals(
            listOf(loadEffect(query = "paging")),
            clicked.effects,
        )

        val cleared = SearchReducer.reduce(loadedRecent, SearchEvent.ClearRecent)
        assertEquals(listOf(SearchEffect.ClearRecent(null)), cleared.effects)
        assertEquals(
            emptyList<String>(),
            SearchReducer.reduce(cleared.state, SearchEvent.RecentCleared).state.recentSearches,
        )
    }

    @Test
    fun typingRequestsDebouncedSuggestionsAndStaleResponsesAreIgnored() {
        val typing = SearchReducer.reduce(
            base.copy(submittedQuery = "kotlin"),
            SearchEvent.QueryChanged("kot"),
        )
        assertEquals(
            listOf(SearchEffect.LoadSuggestions(null, "kot")),
            typing.effects,
        )
        assertTrue(typing.state.isDrafting)

        val accepted = SearchReducer.reduce(
            typing.state,
            SearchEvent.SuggestionsLoaded(
                "kot",
                listOf(SearchSuggestion("kotlin", "nmb", "A岛")),
            ),
        ).state
        assertTrue(accepted.showsSuggestions)
        assertEquals(1, accepted.suggestions.size)

        val stale = SearchReducer.reduce(
            accepted,
            SearchEvent.SuggestionsLoaded(
                "paging",
                listOf(SearchSuggestion("paging", "nmb", "A岛")),
            ),
        ).state
        assertEquals(listOf("kotlin"), stale.suggestions.map { it.text })

        val applied = SearchReducer.reduce(
            accepted,
            SearchEvent.SuggestionClicked("kotlin"),
        )
        assertEquals("kotlin", applied.state.submittedQuery)
        assertEquals(
            listOf(loadEffect(query = "kotlin")),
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

        val next = SearchReducer.reduce(state, SearchEvent.QueryChanged("")).state

        assertEquals("", next.query)
        assertEquals("", next.submittedQuery)
        assertEquals(SearchPhase.Idle, next.phase)
        assertTrue(next.resultsEmpty)
        assertEquals(listOf("kotlin"), next.recentSearches)
    }

    @Test
    fun staleAppendTokenRestartsAtTheFirstPage() {
        val state = base.copy(
            query = "k",
            submittedQuery = "k",
            topics = listOf(searchTopic("1")),
            phase = SearchPhase.LoadingMore,
            sourceTokens = mapOf("nmb" to PageToken("stale")),
            hasMore = true,
        )

        val reduction = SearchReducer.reduce(
            state,
            SearchEvent.LoadFailed("stale token", append = true, staleToken = true),
        )

        assertTrue(reduction.state.topics.isEmpty())
        assertTrue(reduction.state.sourceTokens.isEmpty())
        assertEquals(SearchPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(loadEffect(query = "k")),
            reduction.effects,
        )
    }

    @Test
    fun lastPageWithoutATokenDoesNotFabricateMore() {
        val state = base.copy(
            query = "k",
            submittedQuery = "k",
            topics = listOf(searchTopic("1")),
            phase = SearchPhase.LoadingMore,
            sourceTokens = mapOf("nmb" to PageToken("last")),
            hasMore = true,
        )

        val loaded = SearchReducer.reduce(
            state,
            loaded(topics = listOf(searchTopic("2")), append = true, hasMore = false),
        ).state

        assertEquals(listOf("1", "2"), loaded.topics.map { it.id })
        assertTrue(loaded.sourceTokens.isEmpty())
        assertFalse(loaded.hasMore)
    }

    @Test
    fun pagingAppendsAndDedupesOnTheServerKey() {
        val pageOne = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(
                topics = listOf(searchTopic("1"), searchTopic("2")),
                posts = listOf(searchPost("p1")),
                hasMore = true,
            ),
        ).state
        assertEquals(emptyMap(), pageOne.sourceTokens)
        assertTrue(pageOne.hasMore)

        val loadingMore = SearchReducer.reduce(
            pageOne.copy(sourceTokens = mapOf("nmb" to PageToken("2"))),
            SearchEvent.LoadMore,
        )
        assertEquals(SearchPhase.LoadingMore, loadingMore.state.phase)
        assertEquals(
            listOf(
                loadEffect(
                    query = "k",
                    tokens = mapOf("nmb" to PageToken("2")),
                    append = true,
                ),
            ),
            loadingMore.effects,
        )

        val pageTwo = SearchReducer.reduce(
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
        val pageOne = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(topics = listOf(searchTopic("1")), posts = listOf(searchPost("p1")), hasMore = true),
        ).state
        // rows: [topic 1, post p1] — move twice to select the post.
        val once = SearchReducer.reduce(pageOne, SearchEvent.MoveSelection(1)).state
        val selected = SearchReducer.reduce(once, SearchEvent.MoveSelection(1)).state
        assertEquals(SearchRow.Post(searchPost("p1")), selected.selectedRow)

        val pageTwo = SearchReducer.reduce(
            selected,
            loaded(topics = listOf(searchTopic("2")), append = true),
        ).state

        // New topic rows shift the flat index; the selected row stays the post.
        assertEquals(SearchRow.Post(searchPost("p1")), pageTwo.selectedRow)
    }

    @Test
    fun keyboardMovesAndActivatesTheSelectedRow() {
        val state = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(topics = listOf(searchTopic("1")), users = listOf(searchUser("u1"))),
        ).state

        val down = SearchReducer.reduce(state, SearchEvent.MoveSelection(1)).state
        assertEquals(0, down.selectedIndex)
        assertEquals(SearchRow.Topic(searchTopic("1")), down.selectedRow)

        val last = SearchReducer.reduce(down, SearchEvent.MoveSelection(1)).state
        assertEquals(1, last.selectedIndex)

        val activated = SearchReducer.reduce(
            last,
            SearchEvent.ActivateRow(last.selectedRow!!),
        )
        assertEquals(
            listOf(SearchEffect.OpenUser("nmb", "u1")),
            activated.effects,
        )
    }

    @Test
    fun tagActivationStartsATagSearch() {
        val state = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k"),
            loaded(tags = listOf(searchTag("compose"))),
        ).state

        val reduction = SearchReducer.reduce(
            state,
            SearchEvent.ActivateRow(SearchRow.Tag(searchTag("compose"))),
        )

        assertEquals("compose", reduction.state.submittedQuery)
        assertEquals(
            listOf(loadEffect(query = "compose")),
            reduction.effects,
        )
    }

    // --- 跳转到 No.x (`search.jumpToFloor`) -------------------------------------------

    @Test
    fun aNumericQueryOffersAJumpOnlyForASourceThatDeclaresIt() {
        val withJump = SearchState(
            sources = listOf(
                SearchSource("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true),
            ),
        )
        val offered = SearchReducer.reduce(
            withJump,
            SearchEvent.QueryChanged("12345"),
        ).state
        assertEquals(SearchJumpOffer(floor = 12345, sourceId = "tieba", sourceName = "贴吧"), offered.jumpOffer)

        // The fixture sources declare no jump capability, so the chip must not appear.
        val noJump = SearchReducer.reduce(
            base,
            SearchEvent.QueryChanged("12345"),
        ).state
        assertNull(noJump.jumpOffer)
    }

    @Test
    fun aNonNumericOrZeroQueryNeverOffersAJump() {
        val withJump = SearchState(
            sources = listOf(SearchSource("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true)),
        )
        listOf("abc", "12a", "0", "-3", "007", "").forEach { text ->
            val state = SearchReducer.reduce(withJump, SearchEvent.QueryChanged(text)).state
            assertNull(state.jumpOffer, "'$text' must not become a jump offer")
        }
    }

    @Test
    fun activatingAPageScopedJumpOpensThatThreadId() {
        val state = SearchReducer.reduce(
            SearchState(
                sources = listOf(SearchSource("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true)),
            ),
            SearchEvent.QueryChanged("987"),
        ).state

        val reduction = SearchReducer.reduce(state, SearchEvent.ActivateJump)

        // No topic is open, so the number is the 串号 the reference clients open directly.
        assertEquals(
            listOf(SearchEffect.OpenThread("tieba", "987")),
            reduction.effects,
        )
    }

    @Test
    fun activatingAThreadScopedJumpAsksForThatFloor() {
        val state = SearchReducer.reduce(
            SearchState(
                sources = listOf(SearchSource("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true)),
                jumpTopicId = "t1",
            ),
            SearchEvent.QueryChanged("42"),
        ).state

        val reduction = SearchReducer.reduce(state, SearchEvent.ActivateJump)

        assertEquals(listOf(SearchEffect.OpenFloor("tieba", "t1", 42)), reduction.effects)
    }

    // --- per-tab cursors (`search.tabs`) --------------------------------------------

    @Test
    fun eachTabKeepsItsOwnCursorAndReloadingATabResumesIt() {
        val topicsPage = SearchReducer.reduce(
            base.copy(query = "k", submittedQuery = "k", tab = SearchTab.Topics),
            loaded(topics = listOf(searchTopic("1")), tokens = mapOf("nmb" to PageToken("2")), hasMore = true),
        ).state
        val postsPage = SearchReducer.reduce(
            SearchReducer.reduce(topicsPage, SearchEvent.SelectTab(SearchTab.Posts)).state,
            loaded(posts = listOf(searchPost("p1")), tokens = mapOf("nmb" to PageToken("9")), hasMore = true),
        ).state

        assertEquals(mapOf("nmb" to PageToken("2")), postsPage.tabTokens[SearchTab.Topics])
        assertEquals(mapOf("nmb" to PageToken("9")), postsPage.tabTokens[SearchTab.Posts])

        // Back on Topics: load-more must use the Topics cursor, not the Posts one.
        val back = SearchReducer.reduce(postsPage, SearchEvent.SelectTab(SearchTab.Topics)).state
        val more = SearchReducer.reduce(back, SearchEvent.LoadMore)

        val effect = more.effects.filterIsInstance<SearchEffect.Load>().single()
        assertEquals(mapOf("nmb" to PageToken("2")), effect.request.tokens)
        assertEquals(SearchTab.Topics, effect.request.tab)
        assertTrue(effect.append)
    }

    @Test
    fun aTabWithoutRowsOrCursorLoadsOnSelectionAndOneWithRowsDoesNot() {
        val empty = base.copy(query = "k", submittedQuery = "k")
        val firstOpen = SearchReducer.reduce(empty, SearchEvent.SelectTab(SearchTab.Users))
        assertEquals(1, firstOpen.effects.filterIsInstance<SearchEffect.Load>().size)

        val withRows = SearchReducer.reduce(
            firstOpen.state,
            loaded(users = listOf(searchUser("u1"))),
        ).state
        val back = SearchReducer.reduce(withRows, SearchEvent.SelectTab(SearchTab.All)).state
        val reopened = SearchReducer.reduce(
            SearchReducer.reduce(back, SearchEvent.SelectTab(SearchTab.Users)).state,
            SearchEvent.SelectTab(SearchTab.Users),
        )
        assertTrue(reopened.effects.isEmpty())
    }

    // --- sort / mode / filters (`search.sort`, `search.advanced`) -------------------

    @Test
    fun choosingASortTheSourceDeclaresRestartsTheSearchWithIt() {
        val state = SearchState(
            sources = listOf(
                SearchSource(
                    "discourse",
                    "Discourse",
                    ThreadSourceV2.Discourse,
                    sorts = listOf(SearchSort.Relevance, SearchSort.Latest),
                ),
            ),
            query = "k",
            submittedQuery = "k",
        )

        val reduction = SearchReducer.reduce(state, SearchEvent.SelectSort(SearchSort.Latest))

        assertEquals(SearchSort.Latest, reduction.state.sort)
        assertEquals(
            SearchSort.Latest,
            reduction.effects.filterIsInstance<SearchEffect.Load>().single().request.sort,
        )
    }

    @Test
    fun choosingASortNoSourceDeclaresIsRefusedWithABanner() {
        val reduction = SearchReducer.reduce(base, SearchEvent.SelectSort(SearchSort.Likes))

        assertEquals(SearchSort.Relevance, reduction.state.sort)
        assertTrue(reduction.effects.isEmpty())
        assertTrue(reduction.state.bannerMessage.orEmpty().contains("赞数"))
    }

    @Test
    fun advancedFiltersAreSentWithTheRequestAndClearingResetsThem() {
        val state = SearchState(
            sources = listOf(
                SearchSource(
                    "discourse",
                    "Discourse",
                    ThreadSourceV2.Discourse,
                    hasAdvancedFilters = true,
                    supportsAuthorFilter = true,
                    supportsDateRange = true,
                ),
            ),
            query = "k",
            submittedQuery = "k",
            filtersOpen = true,
        )

        val applied = SearchReducer.reduce(
            state,
            SearchEvent.FiltersChanged(
                SearchFilters(author = "sam", afterDate = "2026-01-02"),
            ),
        )

        assertEquals(2, applied.state.activeFilterCount)
        assertFalse(applied.state.filtersOpen)
        assertEquals(
            SearchFilters(author = "sam", afterDate = "2026-01-02"),
            applied.effects.filterIsInstance<SearchEffect.Load>().single().request.filters,
        )

        val cleared = SearchReducer.reduce(applied.state, SearchEvent.ClearFilters)
        assertTrue(cleared.state.filters.isEmpty)
        assertTrue(
            cleared.effects.filterIsInstance<SearchEffect.Load>().single().request.filters.isEmpty,
        )
    }

    @Test
    fun typingATagAsksTheScopedAutocompleteAndClearingItStops() {
        val state = SearchState(
            sources = listOf(
                SearchSource(
                    "discourse",
                    "Discourse",
                    ThreadSourceV2.Discourse,
                    hasAdvancedFilters = true,
                    supportsTagFilter = true,
                ),
            ),
            selectedSourceId = "discourse",
            filters = SearchFilters(categorySlug = "12"),
        )

        val typing = SearchReducer.reduce(state, SearchEvent.TagQueryChanged("com"))

        val effect = typing.effects.single() as SearchEffect.LoadTagSuggestions
        assertEquals("com", effect.query)
        assertEquals("discourse", effect.sourceId)
        // The panel's category scope travels with the request so the list matches it.
        assertEquals("12", effect.categorySlug)

        val cleared = SearchReducer.reduce(
            typing.state,
            SearchEvent.TagQueryChanged("  "),
        )
        assertTrue(cleared.effects.isEmpty())
        assertTrue(cleared.state.tagSuggestions.isEmpty())
    }

    @Test
    fun tagSuggestionsAreDedupedAndCapped() {
        val state = SearchState(tagSuggestions = emptyList())

        val loaded = SearchReducer.reduce(
            state,
            SearchEvent.TagSuggestionsLoaded(
                query = "co",
                tags = List(20) { "tag$it" } + listOf("tag0", "tag1"),
            ),
        )

        assertEquals(12, loaded.state.tagSuggestions.size)
        assertEquals(loaded.state.tagSuggestions.distinct(), loaded.state.tagSuggestions)
    }
}
