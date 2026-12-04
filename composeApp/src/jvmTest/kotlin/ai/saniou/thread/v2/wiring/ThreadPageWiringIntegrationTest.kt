package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.cache.TopicPollStore
import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.TopicRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.SourceCatalog
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Regression for the seam that page-smoke tests missed: the real repository must fetch a
 * Tieba-style offset page and the adapter must read it back from the cache.
 */
class ThreadPageWiringIntegrationTest {
    @Test
    fun tiebaStylePageSliceIsFetchedCachedAndRendered() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        try {
            val source = OffsetSource()
            val repository = TopicRepositoryImpl(
                db = database,
                sourceCatalog = SingleSourceCatalog(source),
                cache = SqlDelightSourceCache(database),
                refreshCoordinator = ImmediateRefreshCoordinator(),
                cachePolicyProvider = DefaultCachePolicyProvider(),
                freshnessStore = CacheFreshnessStore(database),
                pollStore = TopicPollStore(database),
            )
            val dependencies = DomainThreadDependenciesV2(
                topicRepository = repository,
                sourceRepository = SingleSourceRepository(source),
            )

            val page = dependencies.loadThread(
                ThreadRequestV2(topicId = "385", sourceId = "tieba"),
            ).getOrThrow()

            assertEquals(listOf(1), source.commentPages)
            assertEquals(13, page.totalPages)
            assertTrue(page.hasNext)
            assertEquals(
                listOf(2L, 3L),
                page.posts.filter { it.kind == PostKindV2.Reply }.mapNotNull { it.floor },
            )
            assertEquals(1, page.posts.count { it.kind == PostKindV2.Original })
        } finally {
            driver.close()
        }
    }
}

private class OffsetSource : Source {
    override val id: String = "tieba"
    override val name: String = "Tieba"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsReplies = true,
        commentPageSize = 30,
    )
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")
    val commentPages = mutableListOf<Int>()

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
    override fun topicUrl(topicId: String): String = "https://tieba.test/p/$topicId"

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile("tieba", surface)

    override suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> {
        commentPages += 1
        return Result.success(
            Page(
                items = listOf(
                    comment("1", 1, "主楼"),
                    comment("2", 2, "回复一"),
                    comment("3", 3, "回复二"),
                ),
                next = PageToken("2"),
                hasMore = true,
                totalPages = 13,
                pageIndex = 1,
            ),
        )
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.success(
            Topic(
                id = threadId,
                channelId = "c1",
                channelName = "显卡吧",
                title = "显卡吧传家宝2026.12",
                content = "最后一个月的，真快",
                summary = null,
                author = Author("1", "夜羽真白"),
                createdAt = Instant.fromEpochMilliseconds(1),
                commentCount = 385,
                sourceId = id,
                sourceName = name,
                sourceUrl = topicUrl(threadId),
            ),
        )

    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<Comment>> {
        val page = cursor?.toIntOrNull() ?: 1
        commentPages += page
        return Result.success(
            PagedResult(
                data = listOf(
                    comment("1", 1, "主楼"),
                    comment("2", 2, "回复一"),
                    comment("3", 3, "回复二"),
                ),
                nextCursor = "2",
            ),
        )
    }

    private fun comment(id: String, floor: Long, content: String) = Comment(
        id = id,
        topicId = "385",
        author = Author(id.toString(), "用户$id"),
        createdAt = Instant.fromEpochMilliseconds(floor),
        title = null,
        content = content,
        isAdmin = false,
        floor = floor,
        sourceId = "tieba",
    )
}

private class SingleSourceCatalog(private val source: Source) : SourceCatalog {
    override val descriptors: StateFlow<List<SourceDescriptor>> =
        MutableStateFlow(listOf(SourceDescriptor(source.id, SourceType.TIEBA, source.name)))
    override val availableSources: StateFlow<List<Source>> = MutableStateFlow(listOf(source))
    override fun supports(type: SourceType): Boolean = true
    override suspend fun upsert(descriptor: SourceDescriptor) = Unit
    override suspend fun setEnabled(sourceId: String, enabled: Boolean) = Unit
    override suspend fun remove(sourceId: String) = Unit
    override fun source(sourceId: String): Source? = source.takeIf { it.id == sourceId }
    override fun search(sourceId: String) = null
    override fun userContent(sourceId: String) = null
    override fun posting(sourceId: String) = null
    override fun login(sourceId: String) = null
    override fun subComments(sourceId: String) = null
    override fun reactions(sourceId: String) = null
    override fun userRelation(sourceId: String) = null
    override fun forumDetail(sourceId: String) = null
    override fun topicHub(sourceId: String) = null
    override fun report(sourceId: String) = null
    override fun topicStream(sourceId: String): TopicStreamConnector? = null
}

private class SingleSourceRepository(private val source: Source) : SourceRepository {
    override suspend fun getAggregatedFeed(page: Int, sourceIds: Set<String>?): Result<AggregatedFeedPage> =
        Result.success(AggregatedFeedPage(emptyList()))
    override fun getAvailableSources(): List<Source> = listOf(source)
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(listOf(source))
    override fun getSource(sourceId: String): Source? = source.takeIf { it.id == sourceId }
}

private class ImmediateRefreshCoordinator : RefreshCoordinator {
    override val states: StateFlow<Map<String, RefreshTaskState>> = MutableStateFlow(emptyMap())
    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> = operation()
    override fun clear(key: String) = Unit
}
