package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.feed.SourceFeedFailure
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.FeedConnector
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

/**
 * Feed adapter forwarding: the port's filter/sort/page must reach the real feed
 * connector, the all-source path must merge without letting one failure blank the
 * page, and keyword reads must go through search instead of being dropped.
 */
class DomainFeedDependenciesV2Test {

    private val now = 3_600_000L

    @Test
    fun singleSourceForwardsFilterSortAndPage() = runTest {
        val connector = FakeFeedConnector(
            "discourse",
            Result.success(PagedResult(data = listOf(topic("t1")), nextCursor = "1")),
        )
        val dependencies = dependencies(
            listOf(source("discourse", feed = FullFeedCapabilities)),
            feed = listOf(connector),
        )

        val page = dependencies
            .load(FeedQueryV2(sourceId = "discourse", filter = FeedFilterKindV2.Hot, sort = FeedSortV2.Replies, page = 2))
            .getOrThrow()

        val request = connector.requests.single()
        assertEquals(FeedFilter.HOT, request.filter)
        assertEquals("posts", request.order)
        assertEquals(false, request.ascending)
        assertEquals(2, request.page)
        assertEquals(listOf("discourse:t1"), page.items.map { it.id })
        assertEquals(setOf("discourse"), page.loadedSourceIds)
        assertTrue(page.hasMore)
    }

    @Test
    fun everySortMapsToItsConnectorOrder() = runTest {
        val connector = FakeFeedConnector("discourse", Result.success(PagedResult(emptyList())))
        val dependencies = dependencies(
            listOf(source("discourse", feed = FullFeedCapabilities)),
            feed = listOf(connector),
        )

        dependencies.load(FeedQueryV2(sourceId = "discourse", sort = FeedSortV2.LatestActivity))
        dependencies.load(FeedQueryV2(sourceId = "discourse", sort = FeedSortV2.Created))
        dependencies.load(FeedQueryV2(sourceId = "discourse", sort = FeedSortV2.Replies))

        assertEquals(
            listOf("activity", "created", "posts"),
            connector.requests.map { it.order },
        )
        assertTrue(connector.requests.all { it.ascending == false })
    }

    @Test
    fun unfilteredLatestStillUsesTheConnector() = runTest {
        val connector = FakeFeedConnector("discourse", Result.success(PagedResult(emptyList())))
        val dependencies = dependencies(listOf(source("discourse")), feed = listOf(connector))

        dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()

        assertEquals(FeedFilter.LATEST, connector.requests.single().filter)
    }

    @Test
    fun allSourcesMergeByRecencyDedupeAndKeepPartialFailures() = runTest {
        val discourse = FakeFeedConnector(
            "discourse",
            Result.success(
                PagedResult(
                    data = listOf(
                        topic("t1", sourceId = "discourse", created = 1_000, lastReply = 5_000),
                        topic("t1", sourceId = "discourse", created = 1_000, lastReply = 5_000),
                    ),
                    nextCursor = "1",
                ),
            ),
        )
        val nmb = FakeFeedConnector(
            "nmb",
            Result.failure(IllegalStateException("A岛超时")),
        )
        val tieba = FakeFeedConnector(
            "tieba",
            Result.success(
                PagedResult(
                    data = listOf(topic("b1", sourceId = "tieba", created = 2_000)),
                ),
            ),
        )
        val dependencies = dependencies(
            listOf(source("discourse"), source("nmb"), source("tieba")),
            feed = listOf(discourse, nmb, tieba),
        )

        val page = dependencies.load(FeedQueryV2()).getOrThrow()

        // Newest activity first, one row per "source:topic" identity.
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
        val dependencies = dependencies(
            listOf(source("discourse"), source("nmb")),
            feed = listOf(
                FakeFeedConnector("discourse", Result.failure(IllegalStateException("boom"))),
                FakeFeedConnector("nmb", Result.failure(IllegalStateException("down"))),
            ),
        )

        val error = assertFailsWith<IllegalStateException> {
            dependencies.load(FeedQueryV2()).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("boom"))
        assertTrue(error.message.orEmpty().contains("down"))
    }

    @Test
    fun keywordRoutesToSearchInsteadOfDroppingIt() = runTest {
        val feed = FakeFeedConnector("discourse", Result.success(PagedResult(emptyList())))
        val search = FakeFeedSearchConnector(
            "discourse",
            Result.success(
                ForumSearchResult(
                    topics = listOf(topic("t9", sourceId = "discourse", created = 9_000)),
                ),
            ),
        )
        val dependencies = dependencies(
            listOf(source("discourse", search = true)),
            feed = listOf(feed),
            search = listOf(search),
        )

        val page = dependencies
            .load(FeedQueryV2(sourceId = "discourse", keyword = " kotlin ", page = 1))
            .getOrThrow()

        assertEquals(
            listOf(ForumSearchRequest("kotlin", page = 2, typeFilter = SearchTypeFilter.TOPIC)),
            search.requests,
        )
        assertTrue(feed.requests.isEmpty())
        assertEquals(listOf("discourse:t9"), page.items.map { it.id })
    }

    @Test
    fun keywordWithoutSearchIntegrationFailsInsteadOfReturningAFakeFeed() = runTest {
        val feed = FakeFeedConnector("tieba", Result.success(PagedResult(listOf(topic("b1")))))
        val dependencies = dependencies(listOf(source("tieba")), feed = listOf(feed))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(FeedQueryV2(sourceId = "tieba", keyword = "kotlin")).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("关键词搜索"))
        assertTrue(feed.requests.isEmpty())
    }

    @Test
    fun followingFilterFailsBecauseTheDomainFeedHasNoEquivalent() = runTest {
        val connector = FakeFeedConnector("discourse", Result.success(PagedResult(emptyList())))
        val dependencies = dependencies(listOf(source("discourse")), feed = listOf(connector))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies
                .load(FeedQueryV2(sourceId = "discourse", filter = FeedFilterKindV2.Following))
                .getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("关注"))
        assertTrue(connector.requests.isEmpty())
    }

    @Test
    fun filterWithoutFeedConnectorFailsInsteadOfFallingBackSilently() = runTest {
        val repository = FakeFeedSourceRepository(listOf(source("tieba")))
        val dependencies = DomainFeedDependenciesV2(sourceRepository = repository, nowMs = { now })

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies
                .load(FeedQueryV2(sourceId = "tieba", filter = FeedFilterKindV2.Hot))
                .getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("筛选"))
        assertTrue(repository.aggregatedCalls.isEmpty())
    }

    @Test
    fun plainLatestWithoutConnectorFallsBackToTheAggregatedFeed() = runTest {
        val repository = FakeFeedSourceRepository(
            listOf(source("tieba")),
            aggregated = { _, _ ->
                Result.success(
                    AggregatedFeedPage(topics = listOf(topic("b1", sourceId = "tieba")), hasMore = true),
                )
            },
        )
        val dependencies = DomainFeedDependenciesV2(sourceRepository = repository, nowMs = { now })

        val page = dependencies.load(FeedQueryV2(sourceId = "tieba", page = 1)).getOrThrow()

        assertEquals(2 to setOf("tieba"), repository.aggregatedCalls.single())
        assertEquals(listOf("tieba:b1"), page.items.map { it.id })
        assertTrue(page.hasMore)
    }

    @Test
    fun allSourcesWithoutConnectorsUseOneAggregateCall() = runTest {
        val repository = FakeFeedSourceRepository(
            listOf(source("tieba"), source("nmb")),
            aggregated = { _, _ ->
                Result.success(
                    AggregatedFeedPage(
                        topics = listOf(
                            topic("b1", sourceId = "tieba"),
                            topic("n1", sourceId = "nmb"),
                        ),
                        failures = listOf(SourceFeedFailure("nmb", "A岛", "down")),
                        hasMore = true,
                    ),
                )
            },
        )
        val dependencies = DomainFeedDependenciesV2(sourceRepository = repository, nowMs = { now })

        val page = dependencies.load(FeedQueryV2(page = 2)).getOrThrow()

        assertEquals(3 to setOf("tieba", "nmb"), repository.aggregatedCalls.single())
        assertEquals(2, page.items.size)
        // The aggregate reported A岛 as failed, so only tieba counts as loaded.
        assertEquals(setOf("tieba"), page.loadedSourceIds)
        assertTrue(page.hasMore)
        assertEquals(
            listOf(FeedSourceFailureV2("nmb", "A岛", "down")),
            page.failures,
        )
    }

    @Test
    fun latestOnlySourceNeverReceivesUndeclaredAxes() = runTest {
        val connector = FakeFeedConnector("tieba", Result.success(PagedResult(emptyList())))
        val dependencies = dependencies(listOf(source("tieba")), feed = listOf(connector))

        dependencies.load(FeedQueryV2(sourceId = "tieba")).getOrThrow()

        val request = connector.requests.single()
        assertEquals(FeedFilter.LATEST, request.filter)
        assertEquals(null, request.order)
        assertEquals(null, request.ascending)
        assertEquals(null, request.period)
        assertEquals(emptyList(), request.tags)
        assertEquals(null, request.categoryId)
    }

    @Test
    fun undeclaredFilterFailsWithoutHittingTheConnector() = runTest {
        val connector = FakeFeedConnector("tieba", Result.success(PagedResult(emptyList())))
        val dependencies = dependencies(listOf(source("tieba")), feed = listOf(connector))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(FeedQueryV2(sourceId = "tieba", filter = FeedFilterKindV2.Hot)).getOrThrow()
        }

        assertTrue(error.message.orEmpty().contains("热门"))
        assertTrue(connector.requests.isEmpty())
    }

    @Test
    fun undeclaredSortFailsWithoutHittingTheConnector() = runTest {
        val connector = FakeFeedConnector("tieba", Result.success(PagedResult(emptyList())))
        val dependencies = dependencies(listOf(source("tieba")), feed = listOf(connector))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(FeedQueryV2(sourceId = "tieba", sort = FeedSortV2.Created)).getOrThrow()
        }

        assertTrue(error.message.orEmpty().contains("排序"))
        assertTrue(connector.requests.isEmpty())
    }

    @Test
    fun tagPeriodAndCategoryAxesAreForwardedOnlyWhenDeclared() = runTest {
        val limited = FakeFeedConnector("tieba", Result.success(PagedResult(emptyList())))
        val limitedDependencies = dependencies(listOf(source("tieba")), feed = listOf(limited))

        listOf(
            FeedQueryV2(sourceId = "tieba", tags = listOf("kotlin")),
            FeedQueryV2(sourceId = "tieba", period = "weekly"),
            FeedQueryV2(sourceId = "tieba", categoryId = "12"),
        ).forEach { query ->
            assertFailsWith<UnsupportedOperationException> {
                limitedDependencies.load(query).getOrThrow()
            }
        }
        assertTrue(limited.requests.isEmpty())

        val capable = FakeFeedConnector("discourse", Result.success(PagedResult(emptyList())))
        val capableDependencies = dependencies(
            listOf(source("discourse", feed = FullFeedCapabilities)),
            feed = listOf(capable),
        )

        capableDependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.Hot,
                tags = listOf("kotlin", "compose"),
                period = "weekly",
                categoryId = "12",
            ),
        ).getOrThrow()

        val request = capable.requests.single()
        assertEquals(listOf("kotlin", "compose"), request.tags)
        assertEquals("weekly", request.period)
        assertEquals("12", request.categoryId)
    }

    @Test
    fun partialRetryReadsOnlyTheRequestedSources() = runTest {
        val discourse = FakeFeedConnector(
            "discourse",
            Result.success(PagedResult(listOf(topic("t1", sourceId = "discourse")))),
        )
        val nmb = FakeFeedConnector(
            "nmb",
            Result.success(PagedResult(listOf(topic("n1", sourceId = "nmb")))),
        )
        val dependencies = dependencies(
            listOf(source("discourse"), source("nmb")),
            feed = listOf(discourse, nmb),
        )

        val page = dependencies
            .load(FeedQueryV2(sourceIds = setOf("nmb")))
            .getOrThrow()

        assertTrue(discourse.requests.isEmpty())
        assertEquals(1, nmb.requests.size)
        assertEquals(listOf("nmb:n1"), page.items.map { it.id })
        assertEquals(setOf("nmb"), page.loadedSourceIds)
        assertTrue(page.failures.isEmpty())
    }

    private fun dependencies(
        sources: List<Source>,
        feed: List<FeedConnector> = emptyList(),
        search: List<ForumSearchConnector> = emptyList(),
    ): DomainFeedDependenciesV2 = DomainFeedDependenciesV2(
        sourceRepository = FakeFeedSourceRepository(sources),
        registry = DefaultConnectorRegistry(
            sources = sources.toSet(),
            feedConnectors = feed.toSet(),
            searchConnectors = search.toSet(),
        ),
        nowMs = { now },
    )

    private fun source(
        id: String,
        search: Boolean = false,
        feed: FeedCapabilities = FeedCapabilities.LatestOnly,
    ): FakeFeedSource = FakeFeedSource(
        id = id,
        name = "来源 $id",
        capabilities = SourceCapabilities(supportsSearch = search, feed = feed),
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

private class FakeFeedConnector(
    override val sourceId: String,
    private val result: Result<PagedResult<Topic>>,
) : FeedConnector {
    val requests = mutableListOf<FeedRequest>()

    override suspend fun getFeedPage(request: FeedRequest): Result<PagedResult<Topic>> {
        requests += request
        return result
    }
}

private class FakeFeedSearchConnector(
    override val sourceId: String,
    private val result: Result<ForumSearchResult>,
) : ForumSearchConnector {
    val requests = mutableListOf<ForumSearchRequest>()

    override fun searchTopics(query: String): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<ai.saniou.thread.domain.model.forum.Comment>> =
        flowOf(PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> {
        requests += request
        return result
    }
}

private class FakeFeedSourceRepository(
    private val sources: List<Source>,
    private val aggregated: (Int, Set<String>?) -> Result<AggregatedFeedPage> = { _, _ ->
        Result.success(AggregatedFeedPage(emptyList(), hasMore = false))
    },
) : SourceRepository {
    val aggregatedCalls = mutableListOf<Pair<Int, Set<String>?>>()

    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> {
        aggregatedCalls += page to sourceIds
        return aggregated(page, sourceIds)
    }

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
