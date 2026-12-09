package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub as DomainTopicHub
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.feature.topichub.TopicHubUnsupportedException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class DomainTopicHubDependenciesTest {

    private val nowMs = 10_000_000L

    @Test
    fun mapsTheRealHubAndForwardsNavigation() = runTest {
        val source = fakeSource("tieba", SourceCapabilities(supportsTopicHub = true))
        val connector = FakeTopicHubConnector()
        var openedThread: Pair<String, String>? = null
        var openedForum: Pair<String, String>? = null
        val dependencies = DomainTopicHubDependencies(
            sourceRepository = FakeTopicHubSourceRepository(listOf(source)),
            topicHubRepository = FakeTopicHubRepository(connector),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                topicHubConnectors = setOf(connector),
            ),
            onOpenThread = { sourceId, topicId -> openedThread = sourceId to topicId },
            onOpenForum = { sourceId, channelId -> openedForum = sourceId to channelId },
            nowMs = { nowMs },
        )

        val hub = dependencies.load("tieba", "hub-1", "摄影").getOrThrow()!!

        assertEquals("hub-1", hub.id)
        assertEquals("秋季摄影", hub.name)
        assertEquals(1_200L, hub.discussCount)
        assertEquals("t1", hub.relatedThreads.single().topicId)
        assertEquals("摄影吧", hub.relatedForums.single().name)
        assertEquals(listOf("hub-1"), connector.calls)

        dependencies.openThread("tieba", "t1")
        dependencies.openForum("tieba", "42")
        assertEquals("tieba" to "t1", openedThread)
        assertEquals("tieba" to "42", openedForum)
    }

    @Test
    fun capabilityOrConnectorAbsenceIsUnsupportedNotAGenericFailure() = runTest {
        val plain = fakeSource("nmb", SourceCapabilities.Default)
        val noCapability = DomainTopicHubDependencies(
            sourceRepository = FakeTopicHubSourceRepository(listOf(plain)),
            topicHubRepository = FakeTopicHubRepository(FakeTopicHubConnector("nmb")),
            nowMs = { nowMs },
        )
        assertTrue(
            noCapability.load("nmb", "hub-1", "").exceptionOrNull()
                is TopicHubUnsupportedException,
        )

        val tieba = fakeSource("tieba", SourceCapabilities(supportsTopicHub = true))
        val noConnector = DomainTopicHubDependencies(
            sourceRepository = FakeTopicHubSourceRepository(listOf(tieba)),
            topicHubRepository = FakeTopicHubRepository(FakeTopicHubConnector("tieba")),
            registry = DefaultConnectorRegistry(sources = setOf(tieba)),
            nowMs = { nowMs },
        )
        assertTrue(
            noConnector.load("tieba", "hub-1", "").exceptionOrNull()
                is TopicHubUnsupportedException,
        )
    }

    @Test
    fun connectorFailurePropagatesWithoutInventingAHub() = runTest {
        val source = fakeSource("tieba", SourceCapabilities(supportsTopicHub = true))
        val connector = FakeTopicHubConnector(result = Result.failure(IllegalStateException("话题接口超时")))
        val dependencies = DomainTopicHubDependencies(
            sourceRepository = FakeTopicHubSourceRepository(listOf(source)),
            topicHubRepository = FakeTopicHubRepository(connector),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                topicHubConnectors = setOf(connector),
            ),
            nowMs = { nowMs },
        )

        val result = dependencies.load("tieba", "hub-1", "")

        assertTrue(result.isFailure)
        assertEquals("话题接口超时", result.exceptionOrNull()?.message)
    }
}

private class FakeTopicHubRepository(
    private val connector: TopicHubConnector,
) : TopicHubRepository {
    override suspend fun getTopicHub(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<DomainTopicHub> = connector.getTopicHub(topicId, topicName)
}

private class FakeTopicHubConnector(
    override val sourceId: String = "tieba",
    private val result: Result<DomainTopicHub> = Result.success(testHub()),
) : TopicHubConnector {
    val calls = mutableListOf<String>()

    override suspend fun getTopicHub(topicId: String, topicName: String): Result<DomainTopicHub> {
        calls += topicId
        return result
    }
}

private fun testHub(): DomainTopicHub = DomainTopicHub(
    id = "hub-1",
    name = "秋季摄影",
    description = "记录城市里的秋天。",
    discussCount = 1_200,
    relatedThreads = listOf(
        Topic(
            id = "t1",
            channelId = "42",
            channelName = "摄影吧",
            title = "街角的银杏",
            content = "正文",
            summary = "下午四点的光线最好。",
            author = Author(id = "u1", name = "阿岛"),
            createdAt = Instant.fromEpochMilliseconds(10_000_000L - 7_200_000L),
            commentCount = 18,
            sourceId = "tieba",
            sourceName = "贴吧",
            sourceUrl = "https://tieba.baidu.com/p/t1",
        ),
    ),
    relatedForums = listOf(
        Channel(
            id = "42",
            name = "摄影吧",
            displayName = "摄影吧",
            description = "拍照与器材",
            descriptionText = "拍照与器材",
            groupId = "g",
            groupName = "相关吧",
            sourceName = "贴吧",
            sourceId = "tieba",
            sort = 0,
            topicCount = 100,
            postCount = 500,
            autoDelete = null,
        ),
    ),
)

private fun fakeSource(
    id: String,
    capabilities: SourceCapabilities,
): Source = object : Source {
    override val id: String = id
    override val name: String = id
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = capabilities
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual("登录", "", emptyList())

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

private class FakeTopicHubSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ) = Result.success(ai.saniou.thread.domain.model.feed.AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)
    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
