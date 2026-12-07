package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Feed token wiring: each source keeps its own opaque token and merge buffer. */
class DomainFeedDependenciesV2Test {

    private val now = 3_600_000L

    @Test
    fun singleSourceForwardsFilterSortAndStoresTheReturnedToken() = runTest {
        val source = source("discourse", feed = FullFeedCapabilities)
        source.feedPage = { request, feedRequest ->
            assertEquals(PageAnchor.Start, request.anchor)
            Result.success(
                Page(items = listOf(topic("t1")), next = PageToken("next-1"), hasMore = true),
            )
        }
        val dependencies = dependencies(listOf(source))

        val page = dependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.Hot,
                sort = FeedSortV2.Replies,
            ),
        ).getOrThrow()

        val (request, feedRequest) = source.feedRequests.single()
        assertEquals(FeedFilter.HOT, feedRequest.filter)
        assertEquals("posts", feedRequest.order)
        assertEquals(false, feedRequest.ascending)
        assertEquals(listOf("discourse:t1"), page.items.map { it.id })
        assertEquals(setOf("discourse"), page.loadedSourceIds)
        assertEquals(PageToken("next-1"), page.tokens["discourse"])
        assertTrue(page.hasMore)
    }

    @Test
    fun continuationSendsThePreviousTokenInsteadOfAPageNumber() = runTest {
        val source = source("discourse", feed = FullFeedCapabilities)
        source.feedPage = { request, _ ->
            val token = (request.anchor as? PageAnchor.After)?.token
            Result.success(
                Page(
                    items = listOf(topic(if (token == null) "t1" else "t2")),
                    next = if (token == null) PageToken("next-2") else null,
                    hasMore = token == null,
                ),
            )
        }
        val dependencies = dependencies(listOf(source))
        val first = dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()

        val second = dependencies.load(
            FeedQueryV2(sourceId = "discourse", tokens = first.tokens),
        ).getOrThrow()

        assertEquals(PageToken("next-2"), (source.feedRequests[1].first.anchor as PageAnchor.After).token)
        assertEquals(listOf("discourse:t2"), second.items.map { it.id })
        assertTrue(second.tokens.isEmpty())
        assertTrue(!second.hasMore)
    }

    @Test
    fun allSourcesMergeByRecencyDedupeAndKeepPartialFailures() = runTest {
        val discourse = source("discourse", feed = FullFeedCapabilities)
        discourse.feedPage = { _, _ ->
            Result.success(
                Page(
                    items = listOf(
                        topic("t1", sourceId = "discourse", created = 1_000, lastReply = 5_000),
                        topic("t1", sourceId = "discourse", created = 1_000, lastReply = 5_000),
                    ),
                    next = PageToken("d-next"),
                    hasMore = true,
                ),
            )
        }
        val nmb = source("nmb")
        nmb.feedPage = { _, _ -> Result.failure(IllegalStateException("A岛超时")) }
        val tieba = source("tieba")
        tieba.feedPage = { _, _ ->
            Result.success(
                Page(
                    items = listOf(topic("b1", sourceId = "tieba", created = 2_000)),
                    next = PageToken("t-next"),
                    hasMore = true,
                ),
            )
        }
        val dependencies = dependencies(listOf(discourse, nmb, tieba))

        val page = dependencies.load(FeedQueryV2()).getOrThrow()

        assertEquals(listOf("discourse:t1", "tieba:b1"), page.items.map { it.id })
        assertEquals(setOf("discourse", "tieba"), page.loadedSourceIds)
        assertTrue(page.hasMore)
        assertEquals(
            listOf(FeedSourceFailureV2("nmb", "来源 nmb", "A岛超时")),
            page.failures,
        )
    }

    @Test
    fun allSourcesFailOnlyWhenEverySourceFails() = runTest {
        val discourse = source("discourse").apply {
            feedPage = { _, _ -> Result.failure(IllegalStateException("boom")) }
        }
        val nmb = source("nmb").apply {
            feedPage = { _, _ -> Result.failure(IllegalStateException("down")) }
        }
        val dependencies = dependencies(listOf(discourse, nmb))

        val error = assertFailsWith<IllegalStateException> {
            dependencies.load(FeedQueryV2()).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("boom"))
        assertTrue(error.message.orEmpty().contains("down"))
    }

    @Test
    fun lastPageWithRowsDoesNotFabricateMore() = runTest {
        val source = source("discourse", feed = FullFeedCapabilities)
        source.feedPage = { _, _ ->
            Result.success(Page(items = listOf(topic("t1")), next = null, hasMore = false))
        }
        val page = dependencies(listOf(source)).load(FeedQueryV2()).getOrThrow()

        assertEquals(1, page.items.size)
        assertTrue(page.tokens.isEmpty())
        assertTrue(!page.hasMore)
    }

    @Test
    fun keywordRoutesToTheTokenSearchPage() = runTest {
        val source = source("discourse", search = true)
        source.searchPage = { query, request ->
            assertEquals("kotlin", query)
            assertEquals(PageAnchor.Start, request.anchor)
            Result.success(
                Page(
                    items = listOf(topic("t9", sourceId = "discourse", created = 9_000)),
                    next = PageToken("search-next"),
                    hasMore = true,
                ),
            )
        }
        val dependencies = dependencies(listOf(source))

        val page = dependencies.load(
            FeedQueryV2(sourceId = "discourse", keyword = " kotlin "),
        ).getOrThrow()

        assertEquals(listOf("discourse:t9"), page.items.map { it.id })
        assertEquals(PageToken("search-next"), page.tokens["discourse"])
    }

    @Test
    fun keywordWithoutTokenSearchIntegrationFailsInsteadOfReturningAFakeFeed() = runTest {
        val source = source("tieba")
        val dependencies = dependencies(listOf(source))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(FeedQueryV2(sourceId = "tieba", keyword = "kotlin")).getOrThrow()
        }
        assertTrue(error.message.orEmpty().isNotBlank())
    }

    @Test
    fun anUndeclaredFilterFailsBeforeTheSourceIsTouched() = runTest {
        // Tieba's channel feed declares latest only; a `new` read must not silently become a
        // latest page, and the connector must not be called at all.
        val source = source("tieba")
        val dependencies = dependencies(listOf(source))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies
                .load(FeedQueryV2(sourceId = "tieba", filter = FeedFilterKindV2.New))
                .getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("新"))
        assertTrue(source.feedRequests.isEmpty())
    }

    @Test
    fun undeclaredFilterFailsWithoutHittingTheSource() = runTest {
        val source = source("tieba")
        val dependencies = dependencies(listOf(source))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(FeedQueryV2(sourceId = "tieba", filter = FeedFilterKindV2.Hot)).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("热门"))
        assertTrue(source.feedRequests.isEmpty())
    }

    @Test
    fun undeclaredSortFailsWithoutHittingTheSource() = runTest {
        val source = source("tieba")
        val dependencies = dependencies(listOf(source))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(FeedQueryV2(sourceId = "tieba", sort = FeedSortV2.Created)).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("排序"))
        assertTrue(source.feedRequests.isEmpty())
    }

    @Test
    fun tagPeriodAndCategoryAxesAreForwardedOnlyWhenDeclared() = runTest {
        val limited = source("tieba")
        val limitedDependencies = dependencies(listOf(limited))

        listOf(
            FeedQueryV2(sourceId = "tieba", tags = listOf("kotlin")),
            FeedQueryV2(sourceId = "tieba", period = "weekly"),
            FeedQueryV2(sourceId = "tieba", categoryId = "12"),
        ).forEach { query ->
            assertFailsWith<UnsupportedOperationException> {
                limitedDependencies.load(query).getOrThrow()
            }
        }
        assertTrue(limited.feedRequests.isEmpty())

        val capable = source("discourse", feed = FullFeedCapabilities)
        val capableDependencies = dependencies(listOf(capable))

        capableDependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.Hot,
                tags = listOf("kotlin", "compose"),
                period = "weekly",
                categoryId = "12",
            ),
        ).getOrThrow()

        val request = capable.feedRequests.single().second
        assertEquals(listOf("kotlin", "compose"), request.tags)
        assertEquals("weekly", request.period)
        assertEquals("12", request.categoryId)
        // The connector needs the slug to build `/c/{slug}/{id}/l/{filter}.json`; without it the
        // read falls back to the category default view and loses the filter, period and tags.
        assertEquals(null, request.categorySlug, "an uncached category has no slug to send")
    }

    @Test
    fun theCategorySlugIsResolvedFromTheCachedChannelCatalog() = runTest {
        val discourse = source(
            "discourse",
            feed = FullFeedCapabilities,
            // `observeChannels` yields the tree `buildChannelTree` produces: a subcategory hangs
            // off its parent, so the lookup must descend instead of scanning the top level only.
            channels = listOf(
                channel(
                    id = "7",
                    slug = "engineering",
                    children = listOf(channel(id = "8", slug = "sub", parentId = "7")),
                ),
            ),
        )
        val dependencies = dependencies(listOf(discourse))

        dependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.Hot,
                categoryId = "8",
                period = "monthly",
                tags = listOf("kotlin"),
            ),
        ).getOrThrow()

        val request = discourse.feedRequests.single().second
        assertEquals("8", request.categoryId)
        // Nested channels live under their parent in the catalog; the slug is still found.
        assertEquals("sub", request.categorySlug)
        assertEquals("monthly", request.period)
        assertEquals(listOf("kotlin"), request.tags)
    }

    @Test
    fun anExplicitSlugWinsOverTheCachedCatalog() = runTest {
        val discourse = source(
            "discourse",
            feed = FullFeedCapabilities,
            channels = listOf(channel(id = "7", slug = "engineering")),
        )
        val dependencies = dependencies(listOf(discourse))

        dependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.Latest,
                categoryId = "7",
                categorySlug = "explicit-slug",
            ),
        ).getOrThrow()

        assertEquals("explicit-slug", discourse.feedRequests.single().second.categorySlug)
    }

    @Test
    fun partialRetryReadsOnlyTheRequestedSources() = runTest {
        val discourse = source("discourse")
        val nmb = source("nmb")
        nmb.feedPage = { _, _ ->
            Result.success(Page(listOf(topic("n1", sourceId = "nmb")), hasMore = false))
        }
        val dependencies = dependencies(listOf(discourse, nmb))

        val page = dependencies.load(FeedQueryV2(sourceIds = setOf("nmb"))).getOrThrow()

        assertTrue(discourse.feedRequests.isEmpty())
        assertEquals(1, nmb.feedRequests.size)
        assertEquals(listOf("nmb:n1"), page.items.map { it.id })
        assertTrue(page.failures.isEmpty())
    }

    private fun dependencies(sources: List<Source>): DomainFeedDependenciesV2 =
        DomainFeedDependenciesV2(
            sourceRepository = FakeFeedSourceRepository(sources),
            nowMs = { now },
        )

    private fun source(
        id: String,
        search: Boolean = false,
        feed: FeedCapabilities = FeedCapabilities.LatestOnly,
        channels: List<Channel> = emptyList(),
    ): FakeFeedSource = FakeFeedSource(
        id = id,
        name = "来源 $id",
        capabilities = SourceCapabilities(
            supportsSearch = search,
            feed = feed,
            commentPageSize = 30,
        ),
        channels = channels,
    )

    /** A cached channel catalog entry, as `ChannelMapper` builds it (id + slug). */
    private fun channel(
        id: String,
        slug: String?,
        parentId: String? = null,
        children: List<Channel> = emptyList(),
    ): Channel = Channel(
        id = id,
        name = slug ?: id,
        displayName = slug,
        description = "",
        descriptionText = null,
        groupId = "discourse_group",
        groupName = "分类",
        sourceName = "来源 discourse",
        sort = 0,
        topicCount = 0,
        postCount = 0,
        autoDelete = null,
        sourceId = "discourse",
        parentId = parentId,
        slug = slug,
        children = children,
    )

    private fun topic(
        id: String,
        sourceId: String = "discourse",
        created: Long = 1_000,
        lastReply: Long? = null,
    ): Topic = Topic(
        id = id,
        channelId = "c1",
        channelName = "开发",
        title = "主题 $id",
        content = "内容 $id",
        summary = "摘要",
        author = Author(id = "a1", name = "作者"),
        createdAt = Instant.fromEpochMilliseconds(created),
        commentCount = 3,
        sourceId = sourceId,
        sourceName = "来源 $sourceId",
        sourceUrl = "https://example.com/$id",
        lastReplyAt = lastReply,
    )
}

private val FullFeedCapabilities = FeedCapabilities(
    filters = FeedFilter.entries.toSet(),
    supportsSort = true,
    supportsPeriod = true,
    supportsTags = true,
    supportsCategories = true,
    supportsSubset = true,
)

private class FakeFeedSource(
    override val id: String,
    override val name: String,
    override val capabilities: SourceCapabilities = SourceCapabilities(),
    private val channels: List<Channel> = emptyList(),
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    var feedPage: (PageRequest, FeedRequest) -> Result<Page<Topic>> = { _, _ ->
        Result.success(Page(emptyList(), hasMore = false))
    }
    var searchPage: (String, PageRequest) -> Result<Page<Topic>> = { _, _ ->
        Result.failure(UnsupportedOperationException("not part of this test"))
    }
    val feedRequests = mutableListOf<Pair<PageRequest, FeedRequest>>()

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile(id, surface)

    override fun observeChannels(): Flow<List<Channel>> = flowOf(channels)

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)

    override suspend fun getFeedPageV2(
        request: PageRequest,
        feedRequest: FeedRequest,
    ): Result<Page<Topic>> {
        feedRequests += request to feedRequest
        return feedPage(request, feedRequest)
    }

    override suspend fun getSearchPage(
        query: String,
        typeFilter: ai.saniou.thread.domain.model.search.SearchTypeFilter?,
        request: PageRequest,
    ): Result<Page<Topic>> = searchPage(query, request)
}

private class FakeFeedSearchConnector(
    override val sourceId: String,
) : ForumSearchConnector {
    override fun searchTopics(query: String): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<ai.saniou.thread.domain.model.forum.Comment>> =
        flowOf(PagingData.empty())

    override suspend fun search(
        request: ai.saniou.thread.domain.model.search.ForumSearchRequest,
    ): Result<ai.saniou.thread.domain.model.search.ForumSearchResult> =
        Result.success(ai.saniou.thread.domain.model.search.ForumSearchResult())

    override suspend fun suggest(query: String, isForum: Boolean): Result<List<SearchSuggestion>> =
        Result.success(emptyList())
}

private class FakeFeedSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
