package ai.saniou.thread.v2.search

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

    private fun loadEffect(
        query: String,
        sourceId: String? = null,
        tokens: Map<String, PageToken> = emptyMap(),
        append: Boolean = false,
    ): SearchEffectV2.Load = SearchEffectV2.Load(
        request = SearchRequestV2(sourceId = sourceId, query = query, tokens = tokens),
        append = append,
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
            listOf(loadEffect(query = "new")),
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
            listOf(loadEffect(query = "k", sourceId = "nmb")),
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
            listOf(loadEffect(query = "k")),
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
            listOf(loadEffect(query = "paging")),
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
            listOf(
                loadEffect(
                    query = "k",
                    tokens = mapOf("nmb" to PageToken("2")),
                    append = true,
                ),
            ),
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
            listOf(loadEffect(query = "compose")),
            reduction.effects,
        )
    }

    // --- 跳转到 No.x (`search.jumpToFloor`) -------------------------------------------

    @Test
    fun aNumericQueryOffersAJumpOnlyForASourceThatDeclaresIt() {
        val withJump = SearchStateV2(
            sources = listOf(
                SearchSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true),
            ),
        )
        val offered = SearchReducerV2.reduce(
            withJump,
            SearchEventV2.QueryChanged("12345"),
        ).state
        assertEquals(SearchJumpOfferV2(floor = 12345, sourceId = "tieba", sourceName = "贴吧"), offered.jumpOffer)

        // The fixture sources declare no jump capability, so the chip must not appear.
        val noJump = SearchReducerV2.reduce(
            base,
            SearchEventV2.QueryChanged("12345"),
        ).state
        assertNull(noJump.jumpOffer)
    }

    @Test
    fun aNonNumericOrZeroQueryNeverOffersAJump() {
        val withJump = SearchStateV2(
            sources = listOf(SearchSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true)),
        )
        listOf("abc", "12a", "0", "-3", "007", "").forEach { text ->
            val state = SearchReducerV2.reduce(withJump, SearchEventV2.QueryChanged(text)).state
            assertNull(state.jumpOffer, "'$text' must not become a jump offer")
        }
    }

    @Test
    fun activatingAPageScopedJumpOpensThatThreadId() {
        val state = SearchReducerV2.reduce(
            SearchStateV2(
                sources = listOf(SearchSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true)),
            ),
            SearchEventV2.QueryChanged("987"),
        ).state

        val reduction = SearchReducerV2.reduce(state, SearchEventV2.ActivateJump)

        // No topic is open, so the number is the 串号 the reference clients open directly.
        assertEquals(
            listOf(SearchEffectV2.OpenThread("tieba", "987")),
            reduction.effects,
        )
    }

    @Test
    fun activatingAThreadScopedJumpAsksForThatFloor() {
        val state = SearchReducerV2.reduce(
            SearchStateV2(
                sources = listOf(SearchSourceV2("tieba", "贴吧", ThreadSourceV2.Tieba, canJump = true)),
                jumpTopicId = "t1",
            ),
            SearchEventV2.QueryChanged("42"),
        ).state

        val reduction = SearchReducerV2.reduce(state, SearchEventV2.ActivateJump)

        assertEquals(listOf(SearchEffectV2.OpenFloor("tieba", "t1", 42)), reduction.effects)
    }

    // --- per-tab cursors (`search.tabs`) --------------------------------------------

    @Test
    fun eachTabKeepsItsOwnCursorAndReloadingATabResumesIt() {
        val topicsPage = SearchReducerV2.reduce(
            base.copy(query = "k", submittedQuery = "k", tab = SearchTabV2.Topics),
            loaded(topics = listOf(searchTopic("1")), tokens = mapOf("nmb" to PageToken("2")), hasMore = true),
        ).state
        val postsPage = SearchReducerV2.reduce(
            SearchReducerV2.reduce(topicsPage, SearchEventV2.SelectTab(SearchTabV2.Posts)).state,
            loaded(posts = listOf(searchPost("p1")), tokens = mapOf("nmb" to PageToken("9")), hasMore = true),
        ).state

        assertEquals(mapOf("nmb" to PageToken("2")), postsPage.tabTokens[SearchTabV2.Topics])
        assertEquals(mapOf("nmb" to PageToken("9")), postsPage.tabTokens[SearchTabV2.Posts])

        // Back on Topics: load-more must use the Topics cursor, not the Posts one.
        val back = SearchReducerV2.reduce(postsPage, SearchEventV2.SelectTab(SearchTabV2.Topics)).state
        val more = SearchReducerV2.reduce(back, SearchEventV2.LoadMore)

        val effect = more.effects.filterIsInstance<SearchEffectV2.Load>().single()
        assertEquals(mapOf("nmb" to PageToken("2")), effect.request.tokens)
        assertEquals(SearchTabV2.Topics, effect.request.tab)
        assertTrue(effect.append)
    }

    @Test
    fun aTabWithoutRowsOrCursorLoadsOnSelectionAndOneWithRowsDoesNot() {
        val empty = base.copy(query = "k", submittedQuery = "k")
        val firstOpen = SearchReducerV2.reduce(empty, SearchEventV2.SelectTab(SearchTabV2.Users))
        assertEquals(1, firstOpen.effects.filterIsInstance<SearchEffectV2.Load>().size)

        val withRows = SearchReducerV2.reduce(
            firstOpen.state,
            loaded(users = listOf(searchUser("u1"))),
        ).state
        val back = SearchReducerV2.reduce(withRows, SearchEventV2.SelectTab(SearchTabV2.All)).state
        val reopened = SearchReducerV2.reduce(
            SearchReducerV2.reduce(back, SearchEventV2.SelectTab(SearchTabV2.Users)).state,
            SearchEventV2.SelectTab(SearchTabV2.Users),
        )
        assertTrue(reopened.effects.isEmpty())
    }

    // --- sort / mode / filters (`search.sort`, `search.advanced`) -------------------

    @Test
    fun choosingASortTheSourceDeclaresRestartsTheSearchWithIt() {
        val state = SearchStateV2(
            sources = listOf(
                SearchSourceV2(
                    "discourse",
                    "Discourse",
                    ThreadSourceV2.Discourse,
                    sorts = listOf(SearchSort.Relevance, SearchSort.Latest),
                ),
            ),
            query = "k",
            submittedQuery = "k",
        )

        val reduction = SearchReducerV2.reduce(state, SearchEventV2.SelectSort(SearchSort.Latest))

        assertEquals(SearchSort.Latest, reduction.state.sort)
        assertEquals(
            SearchSort.Latest,
            reduction.effects.filterIsInstance<SearchEffectV2.Load>().single().request.sort,
        )
    }

    @Test
    fun choosingASortNoSourceDeclaresIsRefusedWithABanner() {
        val reduction = SearchReducerV2.reduce(base, SearchEventV2.SelectSort(SearchSort.Likes))

        assertEquals(SearchSort.Relevance, reduction.state.sort)
        assertTrue(reduction.effects.isEmpty())
        assertTrue(reduction.state.bannerMessage.orEmpty().contains("赞数"))
    }

    @Test
    fun advancedFiltersAreSentWithTheRequestAndClearingResetsThem() {
        val state = SearchStateV2(
            sources = listOf(
                SearchSourceV2(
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

        val applied = SearchReducerV2.reduce(
            state,
            SearchEventV2.FiltersChanged(
                SearchFilters(author = "sam", afterDate = "2026-01-02"),
            ),
        )

        assertEquals(2, applied.state.activeFilterCount)
        assertFalse(applied.state.filtersOpen)
        assertEquals(
            SearchFilters(author = "sam", afterDate = "2026-01-02"),
            applied.effects.filterIsInstance<SearchEffectV2.Load>().single().request.filters,
        )

        val cleared = SearchReducerV2.reduce(applied.state, SearchEventV2.ClearFilters)
        assertTrue(cleared.state.filters.isEmpty)
        assertTrue(
            cleared.effects.filterIsInstance<SearchEffectV2.Load>().single().request.filters.isEmpty,
        )
    }

    @Test
    fun typingATagAsksTheScopedAutocompleteAndClearingItStops() {
        val state = SearchStateV2(
            sources = listOf(
                SearchSourceV2(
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

        val typing = SearchReducerV2.reduce(state, SearchEventV2.TagQueryChanged("com"))

        val effect = typing.effects.single() as SearchEffectV2.LoadTagSuggestions
        assertEquals("com", effect.query)
        assertEquals("discourse", effect.sourceId)
        // The panel's category scope travels with the request so the list matches it.
        assertEquals("12", effect.categorySlug)

        val cleared = SearchReducerV2.reduce(
            typing.state,
            SearchEventV2.TagQueryChanged("  "),
        )
        assertTrue(cleared.effects.isEmpty())
        assertTrue(cleared.state.tagSuggestions.isEmpty())
    }

    @Test
    fun tagSuggestionsAreDedupedAndCapped() {
        val state = SearchStateV2(tagSuggestions = emptyList())

        val loaded = SearchReducerV2.reduce(
            state,
            SearchEventV2.TagSuggestionsLoaded(
                query = "co",
                tags = List(20) { "tag$it" } + listOf("tag0", "tag1"),
            ),
        )

        assertEquals(12, loaded.state.tagSuggestions.size)
        assertEquals(loaded.state.tagSuggestions.distinct(), loaded.state.tagSuggestions)
    }
}
