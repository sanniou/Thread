package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.FeedConnector
import ai.saniou.thread.domain.source.TrendFetchResult
import ai.saniou.thread.domain.source.TrendSource
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSubsetV2
import ai.saniou.thread.v2.feed.FeedTrendRoleV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Discovery reads: the request axes the new controls add, the category catalog, the trend scopes
 * and the bulk dismiss. Each test asserts either the exact [FeedRequest] the connector receives or
 * the call the connector registry sees — never an intermediate presentation value.
 */
class DomainFeedDiscoverDependenciesV2Test {

    @Test
    fun newSubsetTopPeriodAndAllTagSemanticsReachTheFeedRequest() = runTest {
        val source = discoverableSource("discourse", feed = DiscoverFeedCapabilities)
        val dependencies = dependencies(listOf(source))

        dependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.New,
                subset = FeedSubsetV2.Replies,
                tags = listOf("kotlin", "compose"),
                matchAllTags = true,
            ),
        ).getOrThrow()
        dependencies.load(
            FeedQueryV2(
                sourceId = "discourse",
                filter = FeedFilterKindV2.Top,
                period = "yearly",
            ),
        ).getOrThrow()

        val newRead = source.feedRequests[0].second
        assertEquals(FeedFilter.NEW, newRead.filter)
        assertEquals("replies", newRead.subset)
        assertEquals(listOf("kotlin", "compose"), newRead.tags)
        assertTrue(newRead.matchAllTags)

        val topRead = source.feedRequests[1].second
        assertEquals(FeedFilter.TOP, topRead.filter)
        assertEquals("yearly", topRead.period)
        assertEquals(emptyList(), topRead.tags, "no tag was selected, so none may be sent")
    }

    @Test
    fun theSubsetNeedsItsOwnCapabilityAndTheNewFilter() = runTest {
        val noSubset = discoverableSource(
            "discourse",
            feed = DiscoverFeedCapabilities.copy(supportsSubset = false),
        )
        val dependencies = dependencies(listOf(noSubset))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(
                FeedQueryV2(
                    sourceId = "discourse",
                    filter = FeedFilterKindV2.New,
                    subset = FeedSubsetV2.Topics,
                ),
            ).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("只看主题"))
        assertTrue(noSubset.feedRequests.isEmpty())
    }

    @Test
    fun categoriesAndTrendTabsComeFromTheSourceItself() = runTest {
        val tieba = discoverableSource(
            "tieba",
            channels = listOf(
                channel("1", "综合版1", sourceId = "tieba"),
                channel("2", "时间线", sourceId = "tieba", parentId = "1"),
            ),
            trend = FakeTrendSource(
                "tieba",
                tabs = listOf(
                    TrendTab("tieba_hot", "热议"),
                    TrendTab("tieba_recommend", "推荐"),
                    TrendTab("tieba_concern", "关注"),
                    TrendTab("tieba_topic", "话题"),
                ),
            ),
            feed = DiscoverFeedCapabilities.copy(supportsCategories = true),
        )
        val dependencies = dependencies(listOf(tieba))

        val source = dependencies.sources().single()

        assertEquals(
            listOf(
                FeedTrendRoleV2.Hot to "tieba_hot",
                FeedTrendRoleV2.Recommend to "tieba_recommend",
                FeedTrendRoleV2.Following to "tieba_concern",
            ),
            source.trendTabs.map { it.role to it.id },
            "the 话题 tab is a hub list, not a feed, so it is not offered as a scope",
        )
        assertEquals(listOf("1", "2"), source.categories.map { it.id })
    }

    @Test
    fun aTrendScopeReadsTheSourcesOwnListWithItsCursor() = runTest {
        val trend = FakeTrendSource(
            "tieba",
            tabs = listOf(TrendTab("tieba_concern", "关注")),
        ).apply {
            pages += TrendFetchResult(
                items = listOf(trendItem("101", hotness = "42")),
                nextCursor = "page-2|1700000000",
            )
            pages += TrendFetchResult(items = listOf(trendItem("102")), nextCursor = null)
        }
        val source = discoverableSource("tieba", trend = trend)
        val dependencies = dependencies(listOf(source))

        val first = dependencies.load(
            FeedQueryV2(sourceId = "tieba", trendTabId = "tieba_concern"),
        ).getOrThrow()

        assertEquals("tieba_concern", trend.calls.single().first)
        assertNull(trend.calls.single().second)
        assertEquals(listOf("tieba:101"), first.items.map { it.id })
        assertFalse(first.items.single().replyCountKnown, "a trend row carries no reply count")
        assertEquals("热度 42", first.items.single().hotLabel)
        assertEquals(PageToken("page-2|1700000000"), first.tokens["tieba"])
        assertTrue(first.hasMore)
        assertTrue(source.feedRequests.isEmpty(), "a trend read never goes through the feed connector")

        val second = dependencies.load(
            FeedQueryV2(
                sourceId = "tieba",
                trendTabId = "tieba_concern",
                tokens = first.tokens,
            ),
        ).getOrThrow()

        assertEquals("page-2|1700000000", trend.calls[1].second)
        assertEquals(listOf("tieba:102"), second.items.map { it.id })
        assertTrue(second.tokens.isEmpty())
        assertFalse(second.hasMore)
    }

    @Test
    fun aTrendScopeWithoutTheDeclaredTabFailsInsteadOfReadingTheFeed() = runTest {
        val source = discoverableSource(
            "tieba",
            trend = FakeTrendSource("tieba", tabs = listOf(TrendTab("tieba_hot", "热议"))),
        )
        val dependencies = dependencies(listOf(source))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.load(
                FeedQueryV2(sourceId = "tieba", trendTabId = "tieba_concern"),
            ).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("tieba_concern"))
        assertTrue(source.feedRequests.isEmpty())
    }

    @Test
    fun dismissUsesTheConnectorOfTheNamedSourceAndSet() = runTest {
        val source = discoverableSource("discourse")
        val connector = FakeFeedConnector("discourse")
        val dependencies = dependencies(
            listOf(source),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                feedConnectors = setOf(connector),
            ),
        )

        dependencies.dismiss("discourse", unreadOnly = true).getOrThrow()
        dependencies.dismiss("discourse", unreadOnly = false, categoryId = "7").getOrThrow()

        assertEquals(listOf("unread:"), connector.unreadCalls)
        assertEquals(listOf<String?>("7"), connector.newCalls)
    }

    @Test
    fun dismissFailsForASourceWithoutTheConnector() = runTest {
        val source = discoverableSource("tieba")
        val dependencies = dependencies(listOf(source))

        val error = assertFailsWith<UnsupportedOperationException> {
            dependencies.dismiss("tieba", unreadOnly = true).getOrThrow()
        }
        assertTrue(error.message.orEmpty().isNotBlank())
    }

    private fun dependencies(
        sources: List<Source>,
        registry: DefaultConnectorRegistry? = null,
    ): DomainFeedDependenciesV2 = DomainFeedDependenciesV2(
        sourceRepository = DiscoverSourceRepository(sources),
        registry = registry,
        nowMs = { 0L },
    )

    private fun discoverableSource(
        id: String,
        feed: FeedCapabilities = FeedCapabilities.LatestOnly,
        channels: List<Channel> = emptyList(),
        trend: TrendSource? = null,
    ): FakeDiscoverSource = FakeDiscoverSource(
        id = id,
        name = "来源 $id",
        capabilities = SourceCapabilities(feed = feed, supportsSearch = true),
        channels = channels,
        trendSourceOverride = trend,
    )

    private fun channel(
        id: String,
        name: String,
        sourceId: String,
        parentId: String? = null,
        slug: String? = "slug-$id",
    ): Channel = Channel(
        id = id,
        name = name,
        displayName = name,
        description = "",
        descriptionText = null,
        groupId = "group",
        groupName = "分组",
        sourceName = "来源 $sourceId",
        sort = 0,
        topicCount = 0,
        postCount = 0,
        autoDelete = null,
        sourceId = sourceId,
        parentId = parentId,
        slug = slug,
    )

    private fun trendItem(id: String, hotness: String? = null): TrendItem = TrendItem(
        topicId = id,
        sourceId = "tieba",
        title = "热度条目 $id",
        contentPreview = "摘要",
        rank = null,
        hotness = hotness,
        channel = "综合版1",
        author = "作者",
        isNew = false,
    )
}

internal val DiscoverFeedCapabilities = FeedCapabilities(
    filters = FeedFilter.entries.toSet(),
    supportsSort = true,
    supportsPeriod = true,
    supportsTags = true,
    supportsCategories = true,
    supportsSubset = true,
)

internal class FakeDiscoverSource(
    override val id: String,
    override val name: String,
    override val capabilities: SourceCapabilities = SourceCapabilities(),
    private val channels: List<Channel> = emptyList(),
    private val trendSourceOverride: TrendSource? = null,
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )
    override val trendSource: TrendSource? get() = trendSourceOverride

    var feedPage: (PageRequest, FeedRequest) -> Result<Page<Topic>> = { _, _ ->
        Result.success(Page(emptyList(), hasMore = false))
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
}

internal class FakeTrendSource(
    override val id: String,
    private val tabs: List<TrendTab>,
) : TrendSource {
    val calls = mutableListOf<Pair<String, String?>>()
    val pages = mutableListOf<TrendFetchResult>()

    override val name: String get() = "趋势 $id"

    override fun getTrendTabs(): List<TrendTab> = tabs

    override suspend fun fetchTrendData(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<List<TrendItem>> = fetchTrendPage(tab, params, cursor)
        .map { it.items }

    override suspend fun fetchTrendPage(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<TrendFetchResult> {
        calls += tab.id to cursor
        if (pages.isEmpty()) return Result.success(TrendFetchResult(emptyList()))
        return Result.success(pages.removeAt(0))
    }

    override fun trendDataEnded(
        tab: TrendTab,
        params: TrendParams,
        trends: List<TrendItem>,
    ): Boolean = trends.isEmpty()
}

internal class FakeFeedConnector(override val sourceId: String) : FeedConnector {
    val unreadCalls = mutableListOf<String>()
    val newCalls = mutableListOf<String?>()

    override suspend fun getFeedPage(request: FeedRequest): Result<PagedResult<Topic>> =
        Result.success(PagedResult(emptyList()))

    override suspend fun dismissNewTopics(categoryId: String?): Result<Unit> {
        newCalls += categoryId
        return Result.success(Unit)
    }

    override suspend fun dismissUnreadTopics(
        topicIds: List<String>,
        operation: String,
    ): Result<Unit> {
        unreadCalls += "unread:${topicIds.joinToString(",")}"
        return Result.success(Unit)
    }
}

internal class DiscoverSourceRepository(private val sources: List<Source>) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

internal fun topicRow(
    id: String,
    sourceId: String,
    content: String = "内容",
    title: String = "主题 $id",
    summary: String? = "摘要",
): Topic = Topic(
    id = id,
    channelId = "c1",
    channelName = "开发",
    title = title,
    content = content,
    summary = summary,
    author = Author(id = "a1", name = "作者"),
    createdAt = Instant.fromEpochMilliseconds(1_000),
    commentCount = 3,
    sourceId = sourceId,
    sourceName = "来源 $sourceId",
    sourceUrl = "https://example.com/$id",
)
