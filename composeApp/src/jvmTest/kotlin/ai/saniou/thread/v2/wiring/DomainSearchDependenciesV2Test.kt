package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.v2.search.SearchSourceIssueKindV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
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
        val connector = FakeSearchConnector("discourse")
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(searchable, notSearchable)),
            registry = registry(listOf(searchable, notSearchable), listOf(connector)),
            nowMs = { now },
        )

        val sources = dependencies.sources()

        assertEquals(listOf("discourse"), sources.map { it.id })
        assertEquals("Discourse", sources.single().name)
        assertEquals(ThreadSourceV2.Discourse, sources.single().accent)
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
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb, discourse)),
            registry = registry(listOf(nmb, discourse), listOf(nmbConnector, discourseConnector)),
            nowMs = { now },
        )

        val page = dependencies.search(null, " kotlin ", emptyMap()).getOrThrow()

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
    fun scopedSearchOnlyQueriesTheSelectedSource() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourse = FakeSearchSource("discourse", "Discourse")
        val nmbConnector = FakeSearchConnector(
            "nmb",
            result = Result.success(ForumSearchResult(topics = listOf(topic(id = "1", sourceId = "nmb")))),
        )
        val discourseConnector = FakeSearchConnector("discourse")
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb, discourse)),
            registry = registry(listOf(nmb, discourse), listOf(nmbConnector, discourseConnector)),
            nowMs = { now },
        )

        val page = dependencies.search("nmb", "kotlin", emptyMap()).getOrThrow()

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
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb, discourse)),
            registry = registry(listOf(nmb, discourse), listOf(nmbConnector, discourseConnector)),
            nowMs = { now },
        )

        val page = dependencies.search(null, "kotlin", emptyMap()).getOrThrow()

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
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(tieba)),
            registry = registry(listOf(tieba), listOf(connector)),
            nowMs = { now },
        )

        val page = dependencies.search("tieba", "kotlin", emptyMap()).getOrThrow()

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
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb)),
            registry = registry(listOf(nmb), listOf(connector)),
            nowMs = { now },
        )

        val page = dependencies.search(
            "nmb",
            "kotlin",
            mapOf("nmb" to ai.saniou.thread.domain.paging.PageToken("stale")),
        ).getOrThrow()

        assertTrue(connector.requests.isEmpty())
        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
    }

    @Test
    fun selectedSourceWithNoConnectorIsReportedAsUnsupported() = runTest {
        val reader = FakeSearchSource(
            id = "reader",
            name = "阅读",
            capabilities = SourceCapabilities(supportsSearch = true),
        )
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(reader)),
            registry = registry(listOf(reader), emptyList()),
            nowMs = { now },
        )

        val page = dependencies.search("reader", "kotlin", emptyMap()).getOrThrow()

        assertTrue(page.topics.isEmpty())
        assertEquals(SearchSourceIssueKindV2.Unsupported, page.issues.single().kind)
    }

    @Test
    fun recentsMergeAcrossSourcesAndClearReportsSuccess() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val discourse = FakeSearchSource("discourse", "Discourse")
        val nmbConnector = FakeSearchConnector("nmb", recents = listOf("compose", "paging"))
        val discourseConnector = FakeSearchConnector("discourse", recents = listOf("paging", "search"))
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb, discourse)),
            registry = registry(listOf(nmb, discourse), listOf(nmbConnector, discourseConnector)),
            nowMs = { now },
        )

        assertEquals(
            listOf("compose", "paging", "search"),
            dependencies.recent(null).getOrThrow(),
        )
        assertTrue(dependencies.clearRecent(null).isSuccess)
        assertTrue(nmbConnector.cleared)
        assertTrue(discourseConnector.cleared)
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
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb, discourse)),
            registry = registry(listOf(nmb, discourse), listOf(nmbConnector, discourseConnector)),
            nowMs = { now },
        )

        val suggestions = dependencies.suggest(null, "kot").getOrThrow()

        assertEquals(listOf("kotlin coroutines", "kotlin"), suggestions.map { it.text })
        assertEquals("A岛", suggestions.first().sourceName)
        assertTrue(discourseConnector.suggestionCalls.isEmpty())
    }

    @Test
    fun emptyQueryReturnsNoDataWithoutCallingConnectors() = runTest {
        val nmb = FakeSearchSource("nmb", "A岛")
        val connector = FakeSearchConnector("nmb")
        val dependencies = DomainSearchDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(nmb)),
            registry = registry(listOf(nmb), listOf(connector)),
            nowMs = { now },
        )

        val page = dependencies.search(null, "   ", emptyMap()).getOrThrow()

        assertNull(page.topics.firstOrNull())
        assertTrue(connector.requests.isEmpty())
    }

    private fun registry(
        sources: List<Source>,
        connectors: List<ForumSearchConnector>,
    ): DefaultConnectorRegistry = DefaultConnectorRegistry(
        sources = sources.toSet(),
        searchConnectors = connectors.toSet(),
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
    override val capabilities: SourceCapabilities = SourceCapabilities(supportsSearch = true),
) : Source {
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
    var recents: List<String> = emptyList(),
    var suggestions: List<SearchSuggestion> = emptyList(),
    var clearResult: Result<Unit> = Result.success(Unit),
) : ForumSearchConnector {
    val requests = mutableListOf<ForumSearchRequest>()
    val suggestionCalls = mutableListOf<String>()
    var cleared: Boolean = false

    override fun searchTopics(query: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<Comment>> =
        flowOf(PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> {
        requests += request
        return result
    }

    override suspend fun recentSearches(): Result<List<String>> = Result.success(recents)

    override suspend fun clearRecentSearches(): Result<Unit> {
        cleared = true
        return clearResult
    }

    override suspend fun suggest(query: String, isForum: Boolean): Result<List<SearchSuggestion>> {
        suggestionCalls += query
        return Result.success(suggestions)
    }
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
