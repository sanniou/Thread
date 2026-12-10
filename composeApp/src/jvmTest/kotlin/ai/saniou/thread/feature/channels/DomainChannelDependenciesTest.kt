package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendPayload
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumMember
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.feature.wiring.DomainContentBlockFilter
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ChannelFollowConnector
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.TrendSource
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.feature.wiring.DomainChannelDependencies
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DomainChannelDependenciesTest {

    private val nowMs = 301_000L

    private val child = channel(id = "2", name = "子板块", parentId = "1")
    private val root = channel(id = "1", name = "根板块", children = listOf(child))
    private val timeline = channel(
        id = "tl",
        name = "时间线",
        groupName = "时间线",
        tag = "timeline",
    )

    @Test
    fun sourcesMapAccentAndFilterCatalogIncapableSources() = runTest {
        val supported = FakeForumSource()
        val unsupported = FakeForumSource(
            id = "reader",
            name = "阅读",
            capabilities = SourceCapabilities(supportsChannelCatalog = false),
        )
        val dependencies = dependencies(supported, unsupported)

        val sources = dependencies.sources()

        assertEquals(listOf("nmb"), sources.map { it.id })
        assertEquals("A岛", sources.single().name)
        assertEquals(ThreadSource.Nmbxd, sources.single().accent)
    }

    @Test
    fun observeChannelsMapsTreeTimelineAndDescription() = runTest {
        val source = FakeForumSource(channels = listOf(root, timeline))
        val dependencies = dependencies(source)

        val channels = dependencies.observeChannels("nmb").first()

        assertEquals(listOf("1", "tl"), channels.map { it.id })
        assertEquals("子板块", channels.first().children.single().name)
        assertEquals("板块简介", channels.first().description)
        assertTrue(channels.last().isTimeline)
        assertFalse(channels.first().isTimeline)

        val groups = channels.toChannelGroups()
        assertEquals(listOf("综合", "时间线"), groups.map { it.id })
        assertEquals(2, groups.first().channelCount)
    }

    @Test
    fun loadTopicsHidesBlockedRowsAndReportsTheRealCount() = runTest {
        val source = FakeForumSource(channels = listOf(root, timeline))
        source.topicsPageResult = Result.success(
            Page(
                items = listOf(
                    topic("spam-1", title = "spam 推广"),
                    topic("ok-1", title = "正常讨论"),
                ),
            ),
        )
        val rules = object : ContentBlockRepository {
            override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(blocks())
            override suspend fun getBlocks(): List<ContentBlock> = blocks()
            override suspend fun addKeywordRule(
                keywords: List<String>,
                scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
            ): ContentBlock = error("not used")
            override suspend fun addUserRule(
                userId: String?,
                userName: String?,
                scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
            ): ContentBlock = error("not used")
            override suspend fun removeBlock(id: Long) = Unit
            override suspend fun clearBlocks() = Unit

            private fun blocks() = listOf(
                ContentBlock(type = ContentBlockType.KEYWORD, keywords = listOf("spam")),
            )
        }
        val page = dependencies(source, blockFilter = DomainContentBlockFilter(rules))
            .loadTopics("nmb", "tl", token = null)
            .getOrThrow()

        assertEquals(listOf("ok-1"), page.items.map { it.topicId })
        assertEquals(1, page.hiddenBlocked)
    }

    @Test
    fun loadTopicsForwardsCursorAndTimelineFlagThenMapsThePage() = runTest {
        val source = FakeForumSource(channels = listOf(root, timeline))
        source.topicsPageResult = Result.success(
            Page(
                items = listOf(topic("topic-1", title = "第一条"), topic("topic-2", title = "第二条")),
                next = PageToken("3"),
                hasMore = true,
            ),
        )
        val dependencies = dependencies(source)

        val page = dependencies.loadTopics("nmb", "tl", token = PageToken("2")).getOrThrow()

        assertEquals(
            listOf(Triple<String, PageToken?, Boolean>("tl", PageToken("2"), true)),
            source.topicCalls,
        )
        assertEquals(listOf("topic-1", "topic-2"), page.items.map { it.topicId })
        assertEquals("第一条", page.items.first().feed.title)
        assertEquals("摘要 topic-1", page.items.first().feed.excerpt)
        assertEquals("作者", page.items.first().feed.authorName)
        assertEquals(7L, page.items.first().feed.replyCount)
        assertEquals("5 分钟前", page.items.first().feed.timeLabel)
        assertFalse(page.items.first().pinned)
        assertEquals("3", page.nextToken?.value)
        assertTrue(page.hasMore)
    }

    @Test
    fun forumChannelLoadsWithTimelineFlagOff() = runTest {
        val source = FakeForumSource(channels = listOf(root, timeline))
        val dependencies = dependencies(source)

        dependencies.loadTopics("nmb", "1", token = null).getOrThrow()

        assertEquals(listOf(Triple<String, PageToken?, Boolean>("1", null, false)), source.topicCalls)
    }

    @Test
    fun loadAndRefreshFailuresPropagateWithoutInventingRows() = runTest {
        val source = FakeForumSource(channels = listOf(root))
        source.topicsPageResult = Result.failure(IllegalStateException("板块读取失败"))
        source.refreshResult = Result.failure(IllegalStateException("目录刷新失败"))
        val dependencies = dependencies(source)

        val topics = dependencies.loadTopics("nmb", "1", token = null)
        val refresh = dependencies.refreshChannels("nmb")

        assertTrue(topics.isFailure)
        assertEquals("板块读取失败", topics.exceptionOrNull()?.message)
        assertTrue(refresh.isFailure)
        assertEquals("目录刷新失败", refresh.exceptionOrNull()?.message)
        assertEquals(1, source.refreshCalls)
    }

    @Test
    fun unknownSourceFailsLoudlyAndDoesNotRead() = runTest {
        val source = FakeForumSource(channels = listOf(root))
        val dependencies = dependencies(source)

        val topics = dependencies.loadTopics("missing", "1", token = null)
        val refresh = dependencies.refreshChannels("missing")

        assertTrue(topics.isFailure)
        assertTrue(topics.exceptionOrNull()?.message.orEmpty().contains("missing"))
        assertTrue(refresh.isFailure)
        assertTrue(source.topicCalls.isEmpty())
        assertEquals(0, source.refreshCalls)
    }

    @Test
    fun openThreadForwardsTheMappedTopic() {
        val topic = ChannelTopic(
            topicId = "topic-1",
            feed = ai.saniou.thread.feature.feed.FeedItem(
                id = "nmb:topic-1",
                sourceId = "nmb",
                sourceName = "A岛",
                channelName = "根板块",
                title = "第一条",
            ),
        )
        var opened: ChannelTopic? = null
        val dependencies = DomainChannelDependencies(
            sourceRepository = FakeSourceRepository(listOf(FakeForumSource())),
            onOpenThread = { opened = it },
            nowMs = { nowMs },
        )

        dependencies.openThread(topic)

        assertEquals(topic, opened)
    }

    @Test
    fun channelFollowUsesTheRegisteredConnectorOnly() = runTest {
        val source = FakeForumSource(capabilities = SourceCapabilities(supportsChannelFollow = true))
        val follow = FakeChannelFollowConnector()
        val dependencies = DomainChannelDependencies(
            sourceRepository = FakeSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                channelFollowConnectors = setOf(follow),
            ),
            nowMs = { nowMs },
        )

        assertTrue(dependencies.sources().single().supportsChannelFollow)
        dependencies.setChannelFollow("nmb", "2", "技术版", follow = true).getOrThrow()
        dependencies.setChannelFollow("nmb", "2", "技术版", follow = false).getOrThrow()
        assertEquals(listOf(Triple("2", "技术版", true), Triple("2", "技术版", false)), follow.calls)

        val without = DomainChannelDependencies(
            sourceRepository = FakeSourceRepository(listOf(source)),
            nowMs = { nowMs },
        )
        assertFalse(without.sources().single().supportsChannelFollow)
        assertTrue(without.setChannelFollow("nmb", "2", "技术版", true).isFailure)
    }

    @Test
    fun topicHubsComeFromTheRealTopicTabAndSkipOrdinaryThreads() = runTest {
        val trend = FakeTrendSource()
        val source = FakeForumSource(trendSource = trend)
        val dependencies = dependencies(source)

        assertFalse(dependencies.sources().single().supportsTopicHub)
        val hubs = dependencies.topicHubs("nmb").getOrThrow()

        assertEquals(listOf("hub-1"), hubs.map { it.id })
        assertEquals("秋季摄影", hubs.single().name)
        assertEquals("记录城市里的秋天。", hubs.single().description)
        assertEquals(1, trend.fetchCalls)
    }

    @Test
    fun forumDetailCapabilityComesFromTheConnectorRegistry() = runTest {
        val source = FakeForumSource()
        val other = FakeForumSource(id = "tieba", name = "贴吧")
        val dependencies = DomainChannelDependencies(
            sourceRepository = FakeSourceRepository(listOf(source, other)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source, other),
                forumDetailConnectors = setOf(FakeForumDetailConnector()),
            ),
            nowMs = { nowMs },
        )

        assertEquals(
            listOf("nmb" to true, "tieba" to false),
            dependencies.sources().map { it.id to it.supportsForumDetail },
        )
    }

    @Test
    fun forumDetailMapsTheRealPayloadOneToOne() = runTest {
        val source = FakeForumSource()
        val connector = FakeForumDetailConnector()
        val dependencies = withRegistry(source, connector)

        val detail = dependencies.forumDetail("nmb", "1").getOrThrow()!!

        assertEquals(listOf("1"), connector.requests)
        assertEquals("1", detail.channelId)
        assertEquals("tech", detail.forumName)
        assertEquals("技术吧", detail.title)
        assertEquals("https://nmb.test/avatar.png", detail.avatarUrl)
        assertEquals("讨论工程实践与工具链。", detail.intro)
        assertEquals(12_400L, detail.memberCount)
        assertEquals(3_240L, detail.threadCount)
        assertEquals(98_700L, detail.postCount)
        assertTrue(detail.isFollowed)
        assertEquals(7, detail.level)
        assertEquals("核心会员", detail.levelName)
        assertEquals(
            listOf("成员" to 12_400L, "主题" to 3_240L, "回复" to 98_700L),
            detail.stats,
        )

        assertEquals(listOf("u1", "u2"), detail.members.map { it.userId })
        assertEquals("阿岛", detail.members.first().name)
        assertEquals("https://nmb.test/u1.png", detail.members.first().avatarUrl)
        assertEquals(9, detail.members.first().level)
        // A blank avatar URL is absent, not an empty string.
        assertEquals(null, detail.members.last().avatarUrl)

        assertEquals(listOf("hot-1"), detail.threads.map { it.topicId })
        assertEquals("热门讨论", detail.threads.single().feed.title)
        assertEquals("5 分钟前", detail.threads.single().feed.timeLabel)
    }

    @Test
    fun forumDetailFailuresPropagateWithoutInventingAProfile() = runTest {
        val source = FakeForumSource()
        val connector = FakeForumDetailConnector()
        connector.result = Result.failure(IllegalStateException("吧资料读取失败"))
        val dependencies = withRegistry(source, connector)

        val result = dependencies.forumDetail("nmb", "1")

        assertTrue(result.isFailure)
        assertEquals("吧资料读取失败", result.exceptionOrNull()?.message)
        assertEquals(listOf("1"), connector.requests)
    }

    @Test
    fun forumDetailWithoutAConnectorFailsLoudlyAndDoesNotRead() = runTest {
        val dependencies = dependencies(FakeForumSource())

        assertFalse(dependencies.sources().single().supportsForumDetail)
        val result = dependencies.forumDetail("nmb", "1")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("nmb"))
    }

    // --- 吧内搜索 (`search.inChannel`) ------------------------------------------------

    @Test
    fun onlyASourceWithARealInChannelConnectorOffersTheEntry() = runTest {
        val source = FakeForumSource(
            capabilities = SourceCapabilities(
                supportsChannelCatalog = true,
                search = SearchCapabilities(remote = true, inChannelSearch = true),
            ),
        )
        val connector = FakeInChannelSearchConnector("nmb", emptyList())

        val withConnector = dependencies(
            source,
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                searchConnectors = setOf(connector),
            ),
        )
        val withoutConnector = dependencies(source)

        assertTrue(withConnector.sources().single().supportsInChannelSearch)
        // Declared but unwired: the entry must stay hidden rather than fail on submit.
        assertFalse(withoutConnector.sources().single().supportsInChannelSearch)
    }

    @Test
    fun inChannelSearchUsesTheSearchProfileAndTheChannelScope() = runTest {
        val source = FakeForumSource(
            capabilities = SourceCapabilities(
                supportsChannelCatalog = true,
                search = SearchCapabilities(remote = true, inChannelSearch = true),
            ),
        )
        val connector = FakeInChannelSearchConnector(
            sourceId = "nmb",
            pages = listOf(
                Page(items = listOf(topic(id = "1", title = "命中一")), next = PageToken("2")),
            ),
        )
        val dependencies = dependencies(
            source,
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                searchConnectors = setOf(connector),
            ),
        )

        val page = dependencies.searchChannel("nmb", "1", "综合版", "kotlin", token = null)
            .getOrThrow()

        assertEquals(listOf("1"), page.items.map { it.topicId })
        assertEquals(PageToken("2"), page.nextToken)
        val (query, request) = connector.requests.single()
        assertEquals("kotlin", query)
        // The page size comes from the source's declared search profile, not a constant.
        assertEquals(PagingProfileRegistry.pagingProfile("nmb", "search").pageSize, request.limit)
        assertTrue(request.queryFingerprint.contains("in-channel"))
    }

    @Test
    fun inChannelSearchWithoutTheEndpointFailsInsteadOfReturningAnEmptyPage() = runTest {
        val source = FakeForumSource(
            capabilities = SourceCapabilities(
                supportsChannelCatalog = true,
                search = SearchCapabilities(remote = true, inChannelSearch = true),
            ),
        )
        val dependencies = dependencies(source)

        val error = dependencies.searchChannel("nmb", "1", "综合版", "kotlin", null)
            .exceptionOrNull()

        assertNotNull(error)
        assertTrue(error.message.orEmpty().contains("吧内搜索"))
    }

    private fun withRegistry(
        source: Source,
        connector: ForumDetailConnector,
    ): DomainChannelDependencies = DomainChannelDependencies(
        sourceRepository = FakeSourceRepository(listOf(source)),
        registry = DefaultConnectorRegistry(
            sources = setOf(source),
            forumDetailConnectors = setOf(connector),
        ),
        nowMs = { nowMs },
    )

    private fun dependencies(
        vararg sources: Source,
        registry: ConnectorRegistry? = null,
        blockFilter: DomainContentBlockFilter = DomainContentBlockFilter.Unsupported,
    ) = DomainChannelDependencies(
        sourceRepository = FakeSourceRepository(sources.toList()),
        registry = registry,
        nowMs = { nowMs },
        blockFilter = blockFilter,
    )
}

private class FakeForumSource(
    override val id: String = "nmb",
    override val name: String = "A岛",
    channels: List<Channel> = emptyList(),
    override val capabilities: SourceCapabilities = SourceCapabilities.Default,
    override val trendSource: TrendSource? = null,
) : Source {
    private val catalog = MutableStateFlow(channels)

    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    var refreshResult: Result<Unit> = Result.success(Unit)
    var refreshCalls: Int = 0
    var topicsResult: Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))
    var topicsPageResult: Result<Page<Topic>> = Result.success(Page(emptyList()))
    val topicCalls = mutableListOf<Triple<String, PageToken?, Boolean>>()

    override fun observeChannels(): Flow<List<Channel>> = catalog

    override suspend fun fetchChannels(): Result<Unit> {
        refreshCalls += 1
        return refreshResult
    }

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = topicsResult

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile("nmb", surface)

    override suspend fun getChannelTopicsPage(
        channelId: String,
        request: PageRequest,
        isTimeline: Boolean,
    ): Result<Page<Topic>> {
        topicCalls += Triple(channelId, (request.anchor as? ai.saniou.thread.domain.paging.PageAnchor.After)?.token, isTimeline)
        return topicsPageResult
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> =
        flowOf(catalog.value.firstOrNull { it.id == channelId })
}

/** Only `searchChannelPage` is exercised; every other search method stays default. */
private class FakeInChannelSearchConnector(
    override val sourceId: String,
    private val pages: List<Page<Topic>>,
) : ai.saniou.thread.domain.source.ForumSearchConnector {
    val requests = mutableListOf<Pair<String, PageRequest>>()

    override fun searchTopics(query: String): Flow<androidx.paging.PagingData<Topic>> =
        flowOf(androidx.paging.PagingData.empty())

    override fun searchComments(
        query: String,
    ): Flow<androidx.paging.PagingData<Comment>> = flowOf(androidx.paging.PagingData.empty())

    override suspend fun searchChannelPage(
        channelId: String,
        channelName: String,
        query: String,
        request: PageRequest,
    ): Result<Page<Topic>> {
        requests += query to request
        val index = if (request.anchor is ai.saniou.thread.domain.paging.PageAnchor.After) 1 else 0
        return Result.success(pages.getOrElse(index) { Page(emptyList()) })
    }
}

private class FakeSourceRepository(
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

private fun channel(
    id: String,
    name: String,
    groupName: String = "综合",
    tag: String? = null,
    parentId: String? = null,
    children: List<Channel> = emptyList(),
): Channel = Channel(
    id = id,
    name = name,
    displayName = null,
    description = "<p>板块简介</p>",
    descriptionText = "板块简介",
    groupId = "group-$groupName",
    groupName = groupName,
    sourceName = "nmb",
    sourceId = "nmb",
    sort = 0,
    tag = tag,
    topicCount = 12,
    postCount = 34,
    autoDelete = null,
    parentId = parentId,
    children = children,
)

private fun topic(id: String, title: String) = Topic(
    id = id,
    channelId = "tl",
    channelName = "时间线",
    title = title,
    content = "正文",
    summary = "摘要 $id",
    author = Author(id = "author", name = "作者"),
    createdAt = Instant.fromEpochMilliseconds(1_000),
    commentCount = 7,
    sourceId = "nmb",
    sourceName = "A岛",
    sourceUrl = "https://nmb.test/t/$id",
)

private class FakeChannelFollowConnector : ChannelFollowConnector {
    override val sourceId: String = "nmb"
    val calls = mutableListOf<Triple<String, String, Boolean>>()

    override suspend fun follow(channelId: String, channelName: String): Result<Unit> {
        calls += Triple(channelId, channelName, true)
        return Result.success(Unit)
    }

    override suspend fun unfollow(channelId: String, channelName: String): Result<Unit> {
        calls += Triple(channelId, channelName, false)
        return Result.success(Unit)
    }
}

private class FakeTrendSource : TrendSource {
    override val id: String = "nmb"
    override val name: String = "A岛"
    var fetchCalls = 0

    override fun getTrendTabs(): List<TrendTab> = listOf(TrendTab(id = "tieba_topic", name = "话题"))

    override suspend fun fetchTrendData(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<List<TrendItem>> {
        fetchCalls += 1
        return Result.success(
            listOf(
                TrendItem(
                    topicId = "hub-1",
                    sourceId = "nmb",
                    title = "秋季摄影",
                    contentPreview = "记录城市里的秋天。",
                    rank = null,
                    hotness = null,
                    channel = "摄影吧",
                    author = null,
                    payload = mapOf(
                        TrendPayload.TOPIC_HUB_ID to "hub-1",
                        TrendPayload.TOPIC_HUB_NAME to "秋季摄影",
                    ),
                ),
                TrendItem(
                    topicId = "thread-1",
                    sourceId = "nmb",
                    title = "普通帖子",
                    contentPreview = null,
                    rank = null,
                    hotness = null,
                    channel = "综合版",
                    author = null,
                ),
            ),
        )
    }

    override fun trendDataEnded(
        tab: TrendTab,
        params: TrendParams,
        trends: List<TrendItem>,
    ): Boolean = true
}

private class FakeForumDetailConnector(
    override val sourceId: String = "nmb",
) : ForumDetailConnector {
    val requests = mutableListOf<String>()
    var result: Result<ForumDetail> = Result.success(
        ForumDetail(
            channelId = "1",
            forumName = "tech",
            displayName = "技术吧",
            avatarUrl = "https://nmb.test/avatar.png",
            intro = "  讨论工程实践与工具链。\r\n",
            memberCount = 12_400,
            threadCount = 3_240,
            postCount = 98_700,
            isFollowed = true,
            level = 7,
            levelName = "核心会员",
            members = listOf(
                ForumMember(
                    userId = "u1",
                    name = "阿岛",
                    avatarUrl = "https://nmb.test/u1.png",
                    level = 9,
                ),
                ForumMember(userId = "u2", name = "小K", avatarUrl = " "),
            ),
            threads = listOf(
                Topic(
                    id = "hot-1",
                    channelId = "1",
                    channelName = "技术吧",
                    title = "热门讨论",
                    content = "正文",
                    summary = "热门摘要",
                    author = Author(id = "author", name = "作者"),
                    createdAt = Instant.fromEpochMilliseconds(1_000),
                    commentCount = 3,
                    sourceId = "nmb",
                    sourceName = "A岛",
                    sourceUrl = "https://nmb.test/t/hot-1",
                ),
            ),
        ),
    )

    override suspend fun getForumDetail(channelId: String): Result<ForumDetail> {
        requests += channelId
        return result
    }
}
