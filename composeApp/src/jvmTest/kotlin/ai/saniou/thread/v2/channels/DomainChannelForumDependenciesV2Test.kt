package ai.saniou.thread.v2.channels

import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ChannelBrowseMeta
import ai.saniou.thread.domain.source.ChannelBrowsePage
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelNotifyLevelConnector
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelRosterConnector
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignConnector
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelSignResult
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.domain.source.ChannelTopicsConnector
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumRuleConnector
import ai.saniou.thread.v2.wiring.DomainChannelDependenciesV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.reflect.KType

/**
 * Forum-family port coverage: source flags come from real connector presence, the browse axis is
 * forwarded with the repository request, and local preferences survive a round trip through the
 * settings store with the exact serialized shape.
 */
class DomainChannelForumDependenciesV2Test {

    private val root = portChannel(id = "2", name = "技术版")

    @Test
    fun flagsComeFromRegisteredConnectorsOnly() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val registry = registry(
            source = source,
            rules = FakeRulesConnector(),
            browse = FakeBrowseConnector(),
            sign = FakeSignConnector(),
            notify = FakeNotifyConnector(),
            roster = FakeRosterConnector(),
        )

        val flags = dependencies(source, registry).sources().single()

        assertTrue(flags.supportsForumRules)
        assertTrue(flags.supportsChannelSign)
        assertTrue(flags.supportsChannelSort)
        assertTrue(flags.supportsChannelRoster)
        assertTrue(flags.supportsChannelNotifyLevel)

        val bare = dependencies(source, DefaultConnectorRegistry(sources = setOf(source)))
            .sources().single()
        assertFalse(bare.supportsForumRules)
        assertFalse(bare.supportsChannelSign)
        assertFalse(bare.supportsChannelSort)
        assertFalse(bare.supportsChannelRoster)
        assertFalse(bare.supportsChannelNotifyLevel)
    }

    @Test
    fun browseReceivesTheSortAndClassifyAndItsMetaReachesThePage() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val browse = FakeBrowseConnector()
        val dependencies = dependencies(source, registry(source = source, browse = browse))

        val page = dependencies.loadTopics(
            sourceId = "nmb",
            channelId = "2",
            token = null,
            sort = ChannelTopicSort.SendTime,
            classifyId = "7",
        ).getOrThrow()

        assertEquals(ChannelTopicSort.SendTime, browse.lastSort)
        assertEquals("7", browse.lastClassifyId)
        assertEquals("技术版", browse.lastChannelName)
        assertEquals("7", page.meta?.classifies?.single()?.id)
        assertEquals(listOf("browse-1"), page.items.map { it.topicId })
    }

    @Test
    fun absentConnectorsFailHonestlyInsteadOfAnsweringEmpty() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val dependencies = dependencies(source, DefaultConnectorRegistry(sources = setOf(source)))

        assertTrue(dependencies.forumRules("nmb", "2").isFailure)
        assertTrue(dependencies.signChannel("nmb", "2", "技术版").isFailure)
        assertTrue(dependencies.signAllChannels("nmb", true).isFailure)
        assertTrue(dependencies.channelNotifyLevel("nmb", "2").isFailure)
        assertTrue(dependencies.saveChannelNotifyLevel("nmb", "2", 2).isFailure)
        assertTrue(dependencies.channelRoster("nmb", "2").isFailure)
    }

    @Test
    fun forumPortsForwardToTheirConnectors() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val rules = FakeRulesConnector()
        val sign = FakeSignConnector()
        val notify = FakeNotifyConnector()
        val roster = FakeRosterConnector()
        val dependencies = dependencies(
            source,
            registry(
                source = source,
                rules = rules,
                sign = sign,
                notify = notify,
                roster = roster,
            ),
        )

        assertEquals("技术版吧规", dependencies.forumRules("nmb", "2").getOrThrow().title)
        assertEquals(
            6,
            dependencies.signChannel("nmb", "2", "技术版").getOrThrow().streakDays,
        )
        val batch = dependencies.signAllChannels("nmb", slowMode = false).getOrThrow()
        assertEquals(2, batch.signed)
        assertEquals(listOf("综合版"), sign.progressNames)
        assertEquals(2, dependencies.channelNotifyLevel("nmb", "2").getOrThrow().currentId)
        dependencies.saveChannelNotifyLevel("nmb", "2", 3).getOrThrow()
        assertEquals(listOf(Triple("2", 3, true)), notify.saves)
        assertEquals("吧主甲", dependencies.channelRoster("nmb", "2").getOrThrow().members.first().name)

        assertEquals(listOf("2"), rules.requests)
        assertEquals(listOf(Triple("2", "技术版", true)), sign.requests)
        assertEquals(listOf(false), sign.slowModes)
        assertEquals(listOf("2"), notify.reads)
        assertEquals(listOf("2"), roster.requests)
    }

    @Test
    fun pinsAndSortsArePersistedAsOneSerializedLinePerEntry() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val settings = FakeSettingsRepository()
        val dependencies = dependencies(
            source,
            DefaultConnectorRegistry(sources = setOf(source)),
            settings = settings,
        )

        dependencies.saveChannelPin("nmb", "2", pinned = true).getOrThrow()
        dependencies.saveChannelSort("nmb", "2", ChannelTopicSort.SendTime).getOrThrow()
        dependencies.saveChannelPin("nmb", "2-1", pinned = true).getOrThrow()

        assertEquals("2\n2-1", settings.values["v2.channel.pinned.nmb"])
        assertEquals("2\tSendTime", settings.values["v2.channel.sorts.nmb"])

        val loaded = dependencies.channelPreferences("nmb")
        assertEquals(setOf("2", "2-1"), loaded.pinnedChannelIds)
        assertEquals(mapOf("2" to ChannelTopicSort.SendTime), loaded.sorts)

        dependencies.saveChannelPin("nmb", "2", pinned = false).getOrThrow()
        assertEquals(setOf("2-1"), dependencies.channelPreferences("nmb").pinnedChannelIds)
    }

    @Test
    fun aWriteWithoutAStoreFailsInsteadOfPretending() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val dependencies = dependencies(
            source,
            DefaultConnectorRegistry(sources = setOf(source)),
            settings = null,
        )

        val pin = dependencies.saveChannelPin("nmb", "2", pinned = true)
        val sort = dependencies.saveChannelSort("nmb", "2", ChannelTopicSort.SendTime)

        assertTrue(pin.isFailure, "no settings store means the pin was not saved")
        assertTrue(sort.isFailure, "no settings store means the sort was not saved")
        assertEquals(emptySet(), dependencies.channelPreferences("nmb").pinnedChannelIds)
    }

    @Test
    fun aThrowingStoreIsReportedAsAFailure() = runTest {
        val source = ForumPortsFakeSource(channels = listOf(root))
        val dependencies = dependencies(
            source,
            DefaultConnectorRegistry(sources = setOf(source)),
            settings = ThrowingSettingsRepository(),
        )

        val result = dependencies.saveChannelPin("nmb", "2", pinned = true)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("置顶未保存"))
    }

    private fun dependencies(
        source: Source,
        registry: ai.saniou.thread.domain.source.ConnectorRegistry,
        settings: SettingsRepository? = null,
    ) = DomainChannelDependenciesV2(
        sourceRepository = ForumPortsSourceRepository(listOf(source)),
        registry = registry,
        settings = settings,
        nowMs = { 301_000L },
    )

    private fun registry(
        source: Source,
        rules: ForumRuleConnector? = null,
        browse: ChannelTopicsConnector? = null,
        sign: ChannelSignConnector? = null,
        notify: ChannelNotifyLevelConnector? = null,
        roster: ChannelRosterConnector? = null,
    ) = DefaultConnectorRegistry(
        sources = setOf(source),
        forumRuleConnectors = listOfNotNull(rules).toSet(),
        channelTopicsConnectors = listOfNotNull(browse).toSet(),
        channelSignConnectors = listOfNotNull(sign).toSet(),
        channelNotifyLevelConnectors = listOfNotNull(notify).toSet(),
        channelRosterConnectors = listOfNotNull(roster).toSet(),
    )
}

private class ForumPortsFakeSource(
    override val id: String = "nmb",
    override val name: String = "A岛",
    channels: List<Channel> = emptyList(),
    override val capabilities: SourceCapabilities = SourceCapabilities.Default,
) : Source {
    private val catalog = MutableStateFlow(channels)
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual("登录", "", emptyList())

    override fun observeChannels(): Flow<List<Channel>> = catalog

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<Comment>> = Result.success(PagedResult(emptyList()))

    override fun getChannel(channelId: String): Flow<Channel?> =
        flowOf(catalog.value.firstOrNull { it.id == channelId })

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile("nmb", surface)

    override suspend fun getChannelTopicsPage(
        channelId: String,
        request: PageRequest,
        isTimeline: Boolean,
    ): Result<Page<Topic>> = Result.success(Page(emptyList()))
}

private class ForumPortsSourceRepository(private val sources: List<Source>) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class FakeBrowseConnector(override val sourceId: String = "nmb") : ChannelTopicsConnector {
    var lastSort: ChannelTopicSort? = null
    var lastClassifyId: String? = null
    var lastChannelName: String? = null

    override suspend fun browse(
        channelId: String,
        channelName: String,
        sort: ChannelTopicSort,
        classifyId: String?,
        request: PageRequest,
    ): Result<ChannelBrowsePage> {
        lastSort = sort
        lastClassifyId = classifyId
        lastChannelName = channelName
        return Result.success(
            ChannelBrowsePage(
                page = Page(listOf(portTopic("browse-1"))),
                meta = ChannelBrowseMeta(
                    classifies = listOf(ChannelClassify("7", "攻略")),
                    signedIn = false,
                ),
            ),
        )
    }
}

private class FakeRulesConnector(override val sourceId: String = "nmb") : ForumRuleConnector {
    val requests = mutableListOf<String>()

    override suspend fun getForumRules(channelId: String): Result<ForumRuleDetail> {
        requests += channelId
        return Result.success(ForumRuleDetail(channelId = channelId, title = "技术版吧规"))
    }
}

private class FakeSignConnector(override val sourceId: String = "nmb") : ChannelSignConnector {
    val requests = mutableListOf<Triple<String, String, Boolean>>()
    val slowModes = mutableListOf<Boolean>()
    val progressNames = mutableListOf<String>()

    override suspend fun sign(
        channelId: String,
        channelName: String,
    ): Result<ChannelSignResult> {
        requests += Triple(channelId, channelName, true)
        return Result.success(ChannelSignResult(streakDays = 6))
    }

    override suspend fun signAll(
        slowMode: Boolean,
        onProgress: (ChannelSignProgress) -> Unit,
    ): Result<ChannelSignBatchResult> {
        slowModes += slowMode
        onProgress(ChannelSignProgress(1, 2, "综合版", true))
        progressNames += "综合版"
        return Result.success(ChannelSignBatchResult(signed = 2, failed = 0, total = 2))
    }
}

private class FakeNotifyConnector(override val sourceId: String = "nmb") :
    ChannelNotifyLevelConnector {
    val reads = mutableListOf<String>()
    val saves = mutableListOf<Triple<String, Int, Boolean>>()

    override suspend fun read(channelId: String): Result<ChannelNotifyLevel> {
        reads += channelId
        return Result.success(ChannelNotifyLevel(currentId = 2))
    }

    override suspend fun set(channelId: String, levelId: Int): Result<Unit> {
        saves += Triple(channelId, levelId, true)
        return Result.success(Unit)
    }
}

private class FakeRosterConnector(override val sourceId: String = "nmb") :
    ChannelRosterConnector {
    val requests = mutableListOf<String>()

    override suspend fun getRoster(channelId: String): Result<ChannelRoster> {
        requests += channelId
        return Result.success(testRoster)
    }
}

private class FakeSettingsRepository : SettingsRepository {
    val values = mutableMapOf<String, Any?>()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        values[key] = value
    }

    override suspend fun <T : Any> getValue(key: String, type: KType): T? =
        @Suppress("UNCHECKED_CAST")
        (values[key] as? T)

    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(
            @Suppress("UNCHECKED_CAST")
            (values[key] as? T),
        )
}

/** Every write throws, so the adapter's failure branch is the one under test. */
private class ThrowingSettingsRepository : SettingsRepository {
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        throw IllegalStateException("磁盘只读")
    }

    override suspend fun <T : Any> getValue(key: String, type: KType): T? = null

    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> = flowOf(null)
}

private fun portChannel(
    id: String,
    name: String,
    parentId: String? = null,
): Channel = Channel(
    id = id,
    name = name,
    displayName = null,
    description = "",
    descriptionText = "简介",
    groupId = "g",
    groupName = "综合",
    sourceName = "A岛",
    sourceId = "nmb",
    sort = 0,
    topicCount = 1,
    postCount = 2,
    autoDelete = null,
    parentId = parentId,
)

private fun portTopic(id: String): Topic = Topic(
    id = id,
    channelId = "2",
    channelName = "技术版",
    title = "主题",
    content = "正文",
    author = Author(id = "a", name = "作者"),
    summary = "摘要",
    createdAt = Instant.fromEpochMilliseconds(1_000),
    commentCount = 1,
    sourceId = "nmb",
    sourceName = "A岛",
    sourceUrl = "https://nmb.test/t/$id",
)
