package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PagingKind
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.v2.search.SearchRequestV2
import ai.saniou.thread.v2.search.SearchSourceIssueKindV2
import ai.saniou.thread.v2.search.SearchTabV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DomainSearchDependenciesV2Test {

    private val now = 3_600_000L

    @Test
    fun sourcesOnlyExposeSearchableCatalogEntries() = runTest {
        val searchable = FakeSearchSource(
            id = "discourse",
            name = "Discourse",
            capabilities = SourceCapabilities(supportsSearch = true),
        )
        val notSearchable = FakeSearchSource(
            id = "reader",
            name = "阅读",
            capabilities = SourceCapabilities(supportsSearch = false),
        )
        val dependencies = dependencies(
            sources = listOf(searchable, notSearchable),
            connectors = listOf(FakeSearchConnector("discourse")),
        )

        val sources = dependencies.sources()

        assertEquals(listOf("discourse"), sources.map { it.id })
        assertEquals("Discourse", sources.single().name)
        assertEquals(ThreadSourceV2.Discourse, sources.single().accent)
        // Semantic is never advertised before a probe: the plugin is optional.
        assertFalse(sources.single().supportsSemantic)
    }

    @Test
    fun sourceDeclarationsDriveTheVisibleControls() = runTest {
        val nmb = FakeSearchSource(
            id = "nmb",
            name = "A岛",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = false, local = true, pagedResults = true),
            ),
        )
        val discourse = FakeSearchSource(
            id = "discourse",
            name = "Discourse",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(
                    remote = true,
                    sorts = setOf(SearchSort.Relevance, SearchSort.Latest, SearchSort.Likes),
                    authorFilter = true,
                    tagAutocomplete = true,
                ),
            ),
        )
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(FakeSearchConnector("nmb"), FakeSearchConnector("discourse")),
        )

        val sources = dependencies.sources().associateBy { it.id }

        // A local-only source is labelled 本地缓存 and offers no remote sort choices.
        assertTrue(sources.getValue("nmb").localOnly)
        assertEquals(listOf(SearchSort.Relevance), sources.getValue("nmb").sorts)
        assertFalse(sources.getValue("nmb").hasAdvancedFilters)
        // Only the sorts Discourse really maps to a wire token.
        assertEquals(
            listOf(SearchSort.Relevance, SearchSort.Latest, SearchSort.Likes),
            sources.getValue("discourse").sorts,
        )
        assertTrue(sources.getValue("discourse").hasAdvancedFilters)
        assertTrue(sources.getValue("discourse").supportsAuthorFilter)
        assertFalse(sources.getValue("discourse").supportsDateRange)
    }

    @Test
    fun allSourceSearchAggregatesDedupesAndMapsHits() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourse = FakeSearchSource("discourse", "Discourse")
        val nmbConnector = FakeSearchConnector(
            sourceId = "nmb",
            result = Result.success(
                ForumSearchResult(
                    query = "kotlin",
                    topics = listOf(
                        topic(
                            id = "1",
                            sourceId = "nmb",
                            sourceName = "A岛",
                            title = null,
                            content = "Compose 布局第一行\n第二行",
                            summary = "<p>带 <b>HTML</b> 的摘要</p>",
                            commentCount = 7,
                        ),
                        // Same server id twice in one page must not render twice.
                        topic(id = "1", sourceId = "nmb", sourceName = "A岛"),
                    ),
                    posts = listOf(
                        comment(id = "p1", topicId = "1", sourceId = "nmb", content = "  回复 <b>正文</b> "),
                    ),
                    users = listOf(Author(id = "u1", name = "阿角")),
                    categories = listOf(channel(id = "c1", name = "开发")),
                    tags = listOf("compose", "kotlin"),
                    morePosts = true,
                ),
            ),
        )
        val discourseConnector = FakeSearchConnector(
            sourceId = "discourse",
            result = Result.success(
                ForumSearchResult(
                    topics = listOf(
                        topic(id = "1", sourceId = "discourse", sourceName = "Discourse", title = "Search"),
                    ),
                    users = listOf(Author(id = "u1", name = "sam")),
                ),
            ),
        )
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(nmbConnector, discourseConnector),
        )

        val page = dependencies.search(SearchRequestV2(sourceId = null, query = " kotlin ")).getOrThrow()

        assertEquals(2, page.topics.size)
        // Same topic id under a different source stays a different hit.
        assertEquals(setOf("nmb:1", "discourse:1"), page.topics.map { it.key }.toSet())
        val nmbTopic = page.topics.first { it.sourceId == "nmb" }
        assertEquals("Compose 布局第一行", nmbTopic.title)
        assertEquals("带 HTML 的摘要", nmbTopic.excerpt)
        assertEquals(7, nmbTopic.replyCount)
        assertEquals("1 小时前", nmbTopic.timeLabel)
        assertEquals(ThreadSourceV2.Nmbxd, nmbTopic.accent)

        val post = page.posts.single()
        assertEquals("回复 正文", post.excerpt)
        assertEquals("Compose 布局第一行", post.topicTitle)
        assertEquals(2, page.users.size)
        assertEquals(1, page.channels.size)
        assertEquals(listOf("compose", "kotlin"), page.tags.map { it.tag })
        assertFalse(page.hasMore)
        assertTrue(page.tokens.isEmpty())
        assertEquals(
            setOf(SearchSourceIssueKindV2.Unsupported),
            page.issues.map { it.kind }.toSet(),
        )
        assertEquals(ForumSearchRequest("kotlin", 1), nmbConnector.requests.single())
    }

    @Test
    fun aFilterTheSourceNeverDeclaredIsReportedInsteadOfSilentlyDropped() = runTest {
        // The panel only draws declared axes, so this only happens after switching scope
        // with a filter already set. Returning unfiltered rows would look filtered.
        val tieba = FakeSearchSource(
            id = "tieba",
            name = "贴吧",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, sorts = setOf(SearchSort.Relevance)),
            ),
            profile = numberedProfile(),
        )
        val connector = FakeSearchConnector(
            "tieba",
            pageResult = Result.success(SearchHitPage(topics = Page(items = emptyList()))),
        )
        val dependencies = dependencies(
            sources = listOf(tieba),
            connectors = listOf(connector),
        )

        val page = dependencies.search(
            SearchRequestV2(
                sourceId = "tieba",
                query = "kotlin",
                filters = SearchFilters(author = "sam"),
            ),
        ).getOrThrow()

        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
        assertTrue(page.issues.single().message.contains("作者"))
        assertTrue(connector.pageRequests.isEmpty(), "no request is made for a filter it cannot honour")
    }

    @Test
    fun aFilterTheSourceDoesDeclareIsSent() = runTest {
        val discourse = FakeSearchSource(
            id = "discourse",
            name = "Discourse",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, authorFilter = true),
            ),
            profile = numberedProfile(),
        )
        val connector = FakeSearchConnector(
            "discourse",
            pageResult = Result.success(SearchHitPage(topics = Page(items = emptyList()))),
        )
        val dependencies = dependencies(
            sources = listOf(discourse),
            connectors = listOf(connector),
        )

        dependencies.search(
            SearchRequestV2(
                sourceId = "discourse",
                query = "kotlin",
                filters = SearchFilters(author = "sam"),
            ),
        ).getOrThrow()

        assertEquals("sam", connector.pageSpecs.single().filters.author)
    }

    @Test
    fun scopedSearchOnlyQueriesTheSelectedSource() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourse = FakeSearchSource("discourse", "Discourse")
        val nmbConnector = FakeSearchConnector(
            "nmb",
            result = Result.success(ForumSearchResult(topics = listOf(topic(id = "1", sourceId = "nmb")))),
        )
        val discourseConnector = FakeSearchConnector("discourse")
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(nmbConnector, discourseConnector),
        )

        val page = dependencies.search(SearchRequestV2(sourceId = "nmb", query = "kotlin")).getOrThrow()

        assertEquals(listOf(ForumSearchRequest("kotlin", 1)), nmbConnector.requests)
        assertTrue(discourseConnector.requests.isEmpty())
        assertEquals(1, page.topics.size)
        assertTrue(page.tokens.isEmpty())
    }

    @Test
    fun partialFailureKeepsOtherRowsAndReportsTheBrokenSource() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourse = FakeSearchSource("discourse", "Discourse")
        val nmbConnector = FakeSearchConnector(
            "nmb",
            result = Result.success(ForumSearchResult(topics = listOf(topic(id = "1", sourceId = "nmb")))),
        )
        val discourseConnector = FakeSearchConnector(
            "discourse",
            result = Result.failure(RuntimeException("timeout")),
        )
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(nmbConnector, discourseConnector),
        )

        val page = dependencies.search(SearchRequestV2(sourceId = null, query = "kotlin")).getOrThrow()

        assertEquals(1, page.topics.size)
        val issue = page.issues.first { it.kind == SearchSourceIssueKindV2.Failed }
        assertEquals("discourse", issue.sourceId)
        assertEquals("Discourse", issue.sourceName)
        assertEquals(SearchSourceIssueKindV2.Failed, issue.kind)
        assertEquals("timeout", issue.message)
    }

    @Test
    fun sourceWithoutGroupedEndpointIsUnsupportedNotFaked() = runTest {
        val tieba = FakeSearchSource("tieba", "贴吧")
        val connector = FakeSearchConnector(
            "tieba",
            result = Result.failure(
                UnsupportedOperationException("Source 'tieba' does not expose grouped search"),
            ),
        )
        val dependencies = dependencies(sources = listOf(tieba), connectors = listOf(connector))

        val page = dependencies.search(SearchRequestV2(sourceId = "tieba", query = "kotlin")).getOrThrow()

        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
        assertEquals("贴吧", page.issues.single().sourceName)
    }

    @Test
    fun continuationWithATokenNeverRefetchesTheGroupedFirstPage() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val connector = FakeSearchConnector(
            "nmb",
            result = Result.success(ForumSearchResult(topics = listOf(topic(id = "1", sourceId = "nmb")))),
        )
        val dependencies = dependencies(sources = listOf(nmb), connectors = listOf(connector))

        val page = dependencies.search(
            SearchRequestV2(
                sourceId = "nmb",
                query = "kotlin",
                tokens = mapOf("nmb" to PageToken("stale")),
            ),
        ).getOrThrow()

        assertTrue(connector.requests.isEmpty())
        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
    }

    @Test
    fun richSearchPageCarriesItsTokenIntoTheNextRequest() = runTest {
        val tieba = FakeSearchSource(
            id = "tieba",
            name = "贴吧",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, pagedResults = true),
            ),
            profile = numberedProfile(),
        )
        val connector = FakeSearchConnector(
            sourceId = "tieba",
            pageResult = Result.success(
                SearchHitPage(
                    topics = Page(
                        items = listOf(topic(id = "1", sourceId = "tieba")),
                        next = PageToken("2"),
                    ),
                    users = listOf(Author(id = "u1", name = "阿角")),
                ),
            ),
        )
        val dependencies = dependencies(sources = listOf(tieba), connectors = listOf(connector))

        val page = dependencies.search(SearchRequestV2(sourceId = "tieba", query = "kotlin")).getOrThrow()

        assertEquals(1, page.topics.size)
        assertEquals(mapOf("tieba" to PageToken("2")), page.tokens)
        assertTrue(page.hasMore)
        // The rich path never falls back to the grouped endpoint.
        assertTrue(connector.requests.isEmpty())
        assertEquals("kotlin", connector.pageRequests.single().first)
    }

    @Test
    fun tabSelectsTheWireTypeFilterForPagedSources() = runTest {
        val tieba = FakeSearchSource(
            id = "tieba",
            name = "贴吧",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, pagedResults = true),
            ),
            profile = numberedProfile(),
        )
        val connector = FakeSearchConnector("tieba")
        val dependencies = dependencies(sources = listOf(tieba), connectors = listOf(connector))

        dependencies.search(SearchRequestV2(sourceId = "tieba", query = "k", tab = SearchTabV2.Posts))

        assertEquals(SearchTypeFilter.POST, connector.pageSpecs.single().typeFilter)
    }

    @Test
    fun localModeServesCacheHitsAndLabelsThem() = runTest {
        // A source that also has a remote endpoint uses the shared cache repository for
        // 本地缓存; the cache-only path is covered by the test below.
        val nmb = FakeSearchSource(
            id = "nmb",
            name = "A岛",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, local = true),
            ),
        )
        val cache = FakeGlobalSearch(
            GlobalSearchResponse(
                query = "kotlin",
                results = listOf(
                    GlobalSearchResult(
                        type = GlobalSearchType.TOPIC,
                        id = "9",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        title = "缓存主题",
                        snippet = "缓存摘要",
                        author = "阿角",
                        publishedAtEpochMillis = 0,
                    ),
                    GlobalSearchResult(
                        type = GlobalSearchType.COMMENT,
                        id = "c9",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        title = "2 楼回复",
                        snippet = "缓存回复",
                        publishedAtEpochMillis = 0,
                        contextId = "9",
                    ),
                ),
                topicCount = 1,
                commentCount = 1,
                articleCount = 0,
            ),
        )
        val dependencies = dependencies(
            sources = listOf(nmb),
            connectors = listOf(FakeSearchConnector("nmb")),
            globalSearch = cache,
        )

        val page = dependencies.search(
            SearchRequestV2(sourceId = "nmb", query = "kotlin", mode = ai.saniou.thread.domain.model.search.SearchMode.Local),
        ).getOrThrow()

        assertEquals(listOf("缓存主题"), page.topics.map { it.title })
        assertTrue(page.topics.single().isLocal)
        assertEquals("缓存回复", page.posts.single().excerpt)
        // The cache has no paging contract, so no cursor is invented.
        assertTrue(page.tokens.isEmpty())
        assertFalse(page.hasMore)
        assertEquals(setOf(GlobalSearchType.TOPIC, GlobalSearchType.COMMENT), cache.calls.single())
    }

    @Test
    fun aScopedLocalSearchNeverShowsAnotherSourcesCachedRows() = runTest {
        // The cache is shared, so a 贴吧-scoped 本地缓存 search must not surface A岛 rows
        // that happen to match the same keyword.
        val tieba = FakeSearchSource("tieba", "贴吧")
        val nmb = FakeSearchSource("nmb", "A岛")
        val cache = FakeGlobalSearch(
            GlobalSearchResponse(
                query = "kotlin",
                results = listOf(
                    localHit("nmb", "缓存主题"),
                    localHit("tieba", "贴吧缓存主题"),
                ),
                topicCount = 2,
                commentCount = 0,
                articleCount = 0,
            ),
        )
        val dependencies = dependencies(
            sources = listOf(tieba, nmb),
            connectors = listOf(FakeSearchConnector("tieba"), FakeSearchConnector("nmb")),
            globalSearch = cache,
        )

        val page = dependencies.search(
            SearchRequestV2(
                sourceId = "tieba",
                query = "kotlin",
                mode = ai.saniou.thread.domain.model.search.SearchMode.Local,
            ),
        ).getOrThrow()

        assertEquals(listOf("贴吧缓存主题"), page.topics.map { it.title })
        assertTrue(page.topics.all { it.sourceId == "tieba" })
    }

    @Test
    fun aCacheOnlySourcePagesItsOwnAdapterInsteadOfTheSharedCache() = runTest {
        // NMB's product *is* its cache, and its adapter has a real total and cursor. The
        // shared cache repository cannot page, so routing NMB through it would lose the
        // continuation; this asserts the paged path is the one taken.
        val nmb = FakeSearchSource(
            id = "nmb",
            name = "A岛",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = false, local = true),
            ),
            profile = numberedProfile(),
        )
        val connector = FakeSearchConnector(
            "nmb",
            pageResult = Result.success(
                SearchHitPage(
                    topics = Page(items = listOf(cachedTopic("9")), next = PageToken("2")),
                ),
            ),
        )
        val cache = FakeGlobalSearch(GlobalSearchResponse("kotlin", emptyList(), 0, 0, 0))
        val dependencies = dependencies(
            sources = listOf(nmb),
            connectors = listOf(connector),
            globalSearch = cache,
        )

        val page = dependencies.search(
            SearchRequestV2(
                sourceId = "nmb",
                query = "kotlin",
                mode = ai.saniou.thread.domain.model.search.SearchMode.Local,
            ),
        ).getOrThrow()

        assertEquals(listOf("9"), page.topics.map { it.id })
        assertTrue(page.topics.single().isLocal)
        assertEquals(mapOf("nmb" to PageToken("2")), page.tokens)
        assertTrue(page.hasMore)
        assertTrue(cache.calls.isEmpty(), "the paged adapter wins over the shared cache")
    }

    @Test
    fun localModeWithoutACacheIsReportedInsteadOfEmpty() = runTest {
        val nmb = FakeSearchSource(
            id = "nmb",
            name = "A岛",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, local = true),
            ),
        )
        val dependencies = dependencies(
            sources = listOf(nmb),
            connectors = listOf(FakeSearchConnector("nmb")),
            globalSearch = null,
        )

        val page = dependencies.search(
            SearchRequestV2(sourceId = "nmb", query = "k", mode = ai.saniou.thread.domain.model.search.SearchMode.Local),
        ).getOrThrow()

        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
        assertEquals("本地检索未接入", page.issues.single().message)
    }

    @Test
    fun localOnlySourceRefusesRemoteModeInsteadOfReturningNothing() = runTest {
        val nmb = FakeSearchSource(
            id = "nmb",
            name = "A岛",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = false, local = true),
            ),
        )
        val connector = FakeSearchConnector("nmb")
        val dependencies = dependencies(sources = listOf(nmb), connectors = listOf(connector))

        val page = dependencies.search(SearchRequestV2(sourceId = "nmb", query = "k")).getOrThrow()

        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
        assertTrue(page.issues.single().message.contains("本地缓存"))
        assertTrue(connector.requests.isEmpty())
    }

    @Test
    fun anAggregateRemoteSearchSkipsLocalOnlySourcesWithoutAnIssue() = runTest {
        // NMB has no remote endpoint. In a 全部来源 search its absence is not a failure of
        // this query, so it must not add a permanent "unsupported" banner; selecting it
        // explicitly still fails loudly (the test below).
        val nmb = FakeSearchSource(
            id = "nmb",
            name = "A岛",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = false, local = true),
            ),
        )
        val discourse = FakeSearchSource("discourse", "Discourse")
        val discourseConnector = FakeSearchConnector(
            "discourse",
            pageResult = Result.success(SearchHitPage(topics = Page(items = emptyList()))),
        )
        val nmbConnector = FakeSearchConnector("nmb")
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(nmbConnector, discourseConnector),
        )

        val page = dependencies.search(SearchRequestV2(sourceId = null, query = "kotlin")).getOrThrow()

        // The only issue may be Discourse's own "grouped first page" note; NMB must not
        // contribute one, because nothing about this query failed.
        assertTrue(
            page.issues.none { it.sourceId == "nmb" },
            "a local-only source is not an aggregate failure",
        )
        assertTrue(nmbConnector.requests.isEmpty() && nmbConnector.pageRequests.isEmpty())
        assertTrue(
            discourseConnector.pageRequests.size + discourseConnector.requests.size == 1,
            "the remote source was asked exactly once",
        )
    }

    @Test
    fun selectedSourceWithNoConnectorIsReportedAsUnsupported() = runTest {
        val reader = FakeSearchSource(
            id = "reader",
            name = "阅读",
            capabilities = SourceCapabilities(supportsSearch = true),
        )
        val dependencies = dependencies(sources = listOf(reader), connectors = emptyList())

        val page = dependencies.search(SearchRequestV2(sourceId = "reader", query = "kotlin")).getOrThrow()

        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
    }

    @Test
    fun recentsMergeLocalHistoryWithTheServerList() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourse = FakeSearchSource("discourse", "Discourse")
        val settings = FakeSearchSettingsRepository()
        val history = SearchHistoryStoreV2(settings)
        history.record(null, "offline")
        val nmbConnector = FakeSearchConnector("nmb", recents = listOf("compose", "paging"))
        val discourseConnector = FakeSearchConnector("discourse", recents = listOf("paging", "search"))
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(nmbConnector, discourseConnector),
            history = history,
        )

        assertEquals(
            listOf("offline", "compose", "paging", "search"),
            dependencies.recent(null).getOrThrow(),
        )
        assertTrue(dependencies.clearRecent(null).isSuccess)
        assertTrue(nmbConnector.cleared)
        assertTrue(discourseConnector.cleared)
        assertEquals(emptyList(), dependencies.recent(null).getOrThrow())
    }

    @Test
    fun historyRecordsAndDeletesOneTermPerScope() = runTest {
        val history = SearchHistoryStoreV2(FakeSearchSettingsRepository())
        val dependencies = dependencies(
            sources = listOf(FakeSearchSource("nmb", "A岛")),
            connectors = listOf(FakeSearchConnector("nmb")),
            history = history,
        )

        dependencies.recordRecent("nmb", "compose")
        dependencies.recordRecent("nmb", "paging")
        dependencies.recordRecent(null, "global")

        assertEquals(listOf("paging", "compose"), history.terms("nmb"))
        assertEquals(listOf("global"), history.terms(null))

        dependencies.removeRecent("nmb", "compose").getOrThrow()

        // Only that row is deleted; the other scope is untouched.
        assertEquals(listOf("paging"), history.terms("nmb"))
        assertEquals(listOf("global"), history.terms(null))
    }

    @Test
    fun suggestionsComeFromSuggestionCapableSourcesOnly() = runTest {
        val nmb = FakeSearchSource(
            "nmb",
            "A岛",
            capabilities = SourceCapabilities(supportsSearch = true, supportsSearchSuggestions = true),
        )
        val discourse = FakeSearchSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities(supportsSearch = true, supportsSearchSuggestions = false),
        )
        val nmbConnector = FakeSearchConnector(
            "nmb",
            suggestions = listOf(
                SearchSuggestion(text = "kotlin coroutines", sourceId = "nmb"),
                SearchSuggestion(text = "kotlin", sourceId = "nmb"),
            ),
        )
        val discourseConnector = FakeSearchConnector(
            "discourse",
            suggestions = listOf(SearchSuggestion(text = "should not be used", sourceId = "discourse")),
        )
        val dependencies = dependencies(
            sources = listOf(nmb, discourse),
            connectors = listOf(nmbConnector, discourseConnector),
        )

        val suggestions = dependencies.suggest(null, "kot").getOrThrow()

        assertEquals(listOf("kotlin coroutines", "kotlin"), suggestions.map { it.text })
        assertEquals("A岛", suggestions.first().sourceName)
        assertTrue(discourseConnector.suggestionCalls.isEmpty())
    }

    @Test
    fun tagSuggestionsOnlyQueryTagAutocompleteSources() = runTest {
        val discourse = FakeSearchSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, tagAutocomplete = true),
            ),
        )
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourseConnector = FakeSearchConnector("discourse", tags = listOf("compose", "kotlin"))
        val nmbConnector = FakeSearchConnector("nmb", tags = listOf("should not be used"))
        val dependencies = dependencies(
            sources = listOf(discourse, nmb),
            connectors = listOf(discourseConnector, nmbConnector),
        )

        val tags = dependencies.suggestTags(null, "co").getOrThrow()

        assertEquals(listOf("compose", "kotlin"), tags)
        assertTrue(nmbConnector.tagCalls.isEmpty())
    }

    @Test
    fun tagSuggestionsAreScopedOnlyWhenTheCategoryIsANumericId() = runTest {
        val discourse = FakeSearchSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, tagAutocomplete = true),
            ),
        )
        val connector = FakeSearchConnector("discourse", tags = listOf("compose"))
        val dependencies = dependencies(
            sources = listOf(discourse),
            connectors = listOf(connector),
        )

        dependencies.suggestTags("discourse", "co", categorySlug = "12").getOrThrow()
        dependencies.suggestTags("discourse", "co", categorySlug = "dev").getOrThrow()

        // A slug is not an id: sending it as `categoryId` would be a fabricated parameter.
        assertEquals(listOf<Long?>(12L, null), connector.tagCategoryIds)
    }

    @Test
    fun semanticProbeIsOnlyAskedWhenTheSourceDeclaresIt() = runTest {
        val discourse = FakeSearchSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities(
                supportsSearch = true,
                search = SearchCapabilities(remote = true, semantic = true),
            ),
        )
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourseConnector = FakeSearchConnector("discourse", semantic = true)
        val nmbConnector = FakeSearchConnector("nmb", semantic = true)
        val dependencies = dependencies(
            sources = listOf(discourse, nmb),
            connectors = listOf(discourseConnector, nmbConnector),
        )

        assertTrue(dependencies.probeSemantic("discourse").getOrThrow())
        // A source that does not declare the plugin is never probed.
        assertFalse(dependencies.probeSemantic("nmb").getOrThrow())
        assertEquals(1, discourseConnector.semanticProbes)
        assertEquals(0, nmbConnector.semanticProbes)
    }

    @Test
    fun emptyQueryReturnsNoDataWithoutCallingConnectors() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val connector = FakeSearchConnector("nmb")
        val dependencies = dependencies(sources = listOf(nmb), connectors = listOf(connector))

        val page = dependencies.search(SearchRequestV2(sourceId = null, query = "   ")).getOrThrow()

        assertNull(page.topics.firstOrNull())
        assertTrue(connector.requests.isEmpty())
    }

    private fun numberedProfile(): PagingProfile = PagingProfile(
        kind = PagingKind.NUMBERED,
        pageSize = 20,
        pageBase = 1,
    )

    private fun dependencies(
        sources: List<Source>,
        connectors: List<ForumSearchConnector>,
        history: SearchHistoryStoreV2 = SearchHistoryStoreV2(FakeSearchSettingsRepository()),
        globalSearch: GlobalSearchRepository? = null,
    ): DomainSearchDependenciesV2 = DomainSearchDependenciesV2(
        sourceRepository = FakeSourceRepository(sources),
        registry = DefaultConnectorRegistry(
            sources = sources.toSet(),
            searchConnectors = connectors.toSet(),
        ),
        history = history,
        globalSearch = globalSearch,
        nowMs = { now },
    )

    private fun topic(
        id: String,
        sourceId: String,
        sourceName: String = "A岛",
        title: String? = "主题 $id",
        content: String = "内容 $id",
        summary: String? = "摘要 $id",
        commentCount: Long = 2,
    ): Topic = Topic(
        id = id,
        channelId = "c1",
        channelName = "开发",
        title = title,
        content = content,
        summary = summary,
        author = Author(id = "a1", name = "作者"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = commentCount,
        sourceId = sourceId,
        sourceName = sourceName,
        sourceUrl = "https://example.com/$id",
    )

    private fun comment(
        id: String,
        topicId: String,
        sourceId: String,
        content: String,
    ): Comment = Comment(
        id = id,
        topicId = topicId,
        author = Author(id = "a2", name = "回复者"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = content,
        isAdmin = false,
        floor = 2,
        sourceId = sourceId,
    )

    private fun channel(id: String, name: String): Channel = Channel(
        id = id,
        name = name,
        displayName = null,
        description = "<p>板块简介</p>",
        descriptionText = "板块简介",
        groupId = "g",
        groupName = "综合",
        sourceName = "Discourse",
        sort = 0,
        topicCount = 1,
        postCount = 2,
        autoDelete = null,
        sourceId = "discourse",
    )
}

private class FakeSearchSource(
    override val id: String,
    override val name: String,
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsSearch = true,
        search = SearchCapabilities(remote = true),
    ),
    /** Declared paging contract; a source without one cannot page, by design. */
    private val profile: PagingProfile? = null,
) : Source {
    override fun pagingProfile(surface: String): PagingProfile? = profile

    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class FakeSearchConnector(
    override val sourceId: String,
    var result: Result<ForumSearchResult> = Result.success(ForumSearchResult()),
    var pageResult: Result<SearchHitPage> = Result.failure(
        UnsupportedOperationException("does not expose a rich search page"),
    ),
    var recents: List<String> = emptyList(),
    var suggestions: List<SearchSuggestion> = emptyList(),
    var tags: List<String> = emptyList(),
    var semantic: Boolean = false,
    var clearResult: Result<Unit> = Result.success(Unit),
) : ForumSearchConnector {
    val requests = mutableListOf<ForumSearchRequest>()
    val pageRequests = mutableListOf<Pair<String, PageRequest>>()
    val pageSpecs = mutableListOf<SearchSpec>()
    val suggestionCalls = mutableListOf<String>()
    val tagCalls = mutableListOf<String>()
    val tagCategoryIds = mutableListOf<Long?>()
    var semanticProbes: Int = 0
    var cleared: Boolean = false

    override fun searchTopics(query: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<Comment>> =
        flowOf(PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> {
        requests += request
        return result
    }

    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> {
        pageRequests += query to request
        pageSpecs += spec
        return pageResult
    }

    override suspend fun probeSemanticSearch(): Result<Boolean> {
        semanticProbes += 1
        return Result.success(semantic)
    }

    override suspend fun recentSearches(): Result<List<String>> = Result.success(recents)

    override suspend fun clearRecentSearches(): Result<Unit> {
        cleared = true
        if (clearResult.isSuccess) recents = emptyList()
        return clearResult
    }

    override suspend fun suggest(query: String, isForum: Boolean): Result<List<SearchSuggestion>> {
        suggestionCalls += query
        return Result.success(suggestions)
    }

    override suspend fun searchTags(
        query: String,
        limit: Int?,
        categoryId: Long?,
    ): Result<List<String>> {
        tagCalls += query
        tagCategoryIds += categoryId
        return Result.success(tags)
    }
}

private fun cachedTopic(id: String): Topic = Topic(
    id = id,
    channelId = "4",
    channelName = "综合版",
    commentCount = 1,
    title = "缓存主题 $id",
    content = "缓存内容",
    summary = "缓存摘要",
    createdAt = kotlin.time.Instant.parse("2026-01-01T00:00:00Z"),
    author = Author(id = "a", name = "阿角"),
    sourceId = "nmb",
    sourceName = "A岛",
    sourceUrl = "https://nmb.ai/thread/$id",
)

private fun localHit(sourceId: String, title: String): GlobalSearchResult = GlobalSearchResult(
    type = GlobalSearchType.TOPIC,
    id = title,
    sourceId = sourceId,
    sourceName = sourceId,
    title = title,
    snippet = "摘要",
    author = "作者",
    publishedAtEpochMillis = 0,
)

private class FakeGlobalSearch(
    private val response: GlobalSearchResponse,
) : GlobalSearchRepository {
    val calls = mutableListOf<Set<GlobalSearchType>>()

    override suspend fun search(
        query: String,
        types: Set<GlobalSearchType>,
        limitPerType: Long,
    ): GlobalSearchResponse {
        calls += types
        return response
    }
}

/** Minimal in-memory `SettingsRepository`; keeps every write for assertions. */
private class FakeSearchSettingsRepository : SettingsRepository {
    private val values: MutableMap<String, Any?> = mutableMapOf()
    val writes: MutableList<Pair<String, Any?>> = mutableListOf()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        writes += key to value
        values[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(values[key] as T?)
}

private class FakeSourceRepository(private val sources: List<Source>) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
