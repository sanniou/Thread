package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.wiring.DomainChannelDependenciesV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class DomainChannelDependenciesV2Test {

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
        assertEquals(ThreadSourceV2.Nmbxd, sources.single().accent)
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

        val groups = channels.toChannelGroupsV2()
        assertEquals(listOf("综合", "时间线"), groups.map { it.id })
        assertEquals(2, groups.first().channelCount)
    }

    @Test
    fun loadTopicsForwardsCursorAndTimelineFlagThenMapsThePage() = runTest {
        val source = FakeForumSource(channels = listOf(root, timeline))
        source.topicsResult = Result.success(
            PagedResult(
                data = listOf(topic("topic-1", title = "第一条"), topic("topic-2", title = "第二条")),
                nextCursor = "2",
            ),
        )
        val dependencies = dependencies(source)

        val page = dependencies.loadTopics("nmb", "tl", cursor = "2").getOrThrow()

        assertEquals(
            listOf(Triple<String, String?, Boolean>("tl", "2", true)),
            source.topicCalls,
        )
        assertEquals(listOf("topic-1", "topic-2"), page.items.map { it.topicId })
        assertEquals("第一条", page.items.first().feed.title)
        assertEquals("摘要 topic-1", page.items.first().feed.excerpt)
        assertEquals("作者", page.items.first().feed.authorName)
        assertEquals(7L, page.items.first().feed.replyCount)
        assertEquals("5 分钟前", page.items.first().feed.timeLabel)
        assertFalse(page.items.first().pinned)
        assertEquals("2", page.nextCursor)
    }

    @Test
    fun forumChannelLoadsWithTimelineFlagOff() = runTest {
        val source = FakeForumSource(channels = listOf(root, timeline))
        val dependencies = dependencies(source)

        dependencies.loadTopics("nmb", "1", cursor = null).getOrThrow()

        assertEquals(listOf(Triple<String, String?, Boolean>("1", null, false)), source.topicCalls)
    }

    @Test
    fun loadAndRefreshFailuresPropagateWithoutInventingRows() = runTest {
        val source = FakeForumSource(channels = listOf(root))
        source.topicsResult = Result.failure(IllegalStateException("板块读取失败"))
        source.refreshResult = Result.failure(IllegalStateException("目录刷新失败"))
        val dependencies = dependencies(source)

        val topics = dependencies.loadTopics("nmb", "1", cursor = null)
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

        val topics = dependencies.loadTopics("missing", "1", cursor = null)
        val refresh = dependencies.refreshChannels("missing")

        assertTrue(topics.isFailure)
        assertTrue(topics.exceptionOrNull()?.message.orEmpty().contains("missing"))
        assertTrue(refresh.isFailure)
        assertTrue(source.topicCalls.isEmpty())
        assertEquals(0, source.refreshCalls)
    }

    @Test
    fun openThreadForwardsTheMappedTopic() {
        val topic = ChannelTopicV2(
            topicId = "topic-1",
            feed = ai.saniou.thread.v2.feed.FeedItemV2(
                id = "nmb:topic-1",
                sourceId = "nmb",
                sourceName = "A岛",
                channelName = "根板块",
                title = "第一条",
            ),
        )
        var opened: ChannelTopicV2? = null
        val dependencies = DomainChannelDependenciesV2(
            sourceRepository = FakeSourceRepository(listOf(FakeForumSource())),
            onOpenThread = { opened = it },
            nowMs = { nowMs },
        )

        dependencies.openThread(topic)

        assertEquals(topic, opened)
    }

    private fun dependencies(vararg sources: Source) = DomainChannelDependenciesV2(
        sourceRepository = FakeSourceRepository(sources.toList()),
        nowMs = { nowMs },
    )
}

private class FakeForumSource(
    override val id: String = "nmb",
    override val name: String = "A岛",
    channels: List<Channel> = emptyList(),
    override val capabilities: SourceCapabilities = SourceCapabilities.Default,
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
    val topicCalls = mutableListOf<Triple<String, String?, Boolean>>()

    override fun observeChannels(): Flow<List<Channel>> = catalog

    override suspend fun fetchChannels(): Result<Unit> {
        refreshCalls += 1
        return refreshResult
    }

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> {
        topicCalls += Triple(channelId, cursor, isTimeline)
        return topicsResult
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> =
        flowOf(catalog.value.firstOrNull { it.id == channelId })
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
