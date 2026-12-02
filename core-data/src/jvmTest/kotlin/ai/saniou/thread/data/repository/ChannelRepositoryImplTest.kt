package ai.saniou.thread.data.repository

import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChannelRepositoryImplTest {
    @Test
    fun channelsAndDetailsAreDelegatedToTheLiveSource() = runBlocking {
        TestDb().use { db ->
            val channel = channel("4", "综合版")
            val source = TestSource(
                id = "nmb",
                channels = listOf(channel),
                channelById = { id: String -> channel.takeIf { it.id == id } },
            )
            val repository = repository(db, source)

            assertEquals(listOf("4"), repository.getChannels("nmb").first().map { it.id })
            assertEquals("综合版", repository.getChannelName("nmb", "4").first())
            assertEquals("综合版", repository.getChannelDetail("nmb", "4").first()?.name)
            assertTrue(repository.getChannels("unknown").first().isEmpty())
            assertNull(repository.getChannelName("unknown", "4").first())
            assertNull(repository.getChannelDetail("unknown", "4").first())
        }
    }

    @Test
    fun recentChannelsFollowVisitOrderAndLastOpenedRoundTrips() = runBlocking {
        TestDb().use { db ->
            val older = channel("4", "Older")
            val newer = channel("5", "Newer")
            val cache = SqlDelightSourceCache(db.database)
            cache.saveChannels(listOf(older.toEntity(), newer.toEntity()))
            val source = TestSource(
                id = "nmb",
                channelById = { id: String -> listOf(older, newer).firstOrNull { it.id == id } },
            )
            val repository = repository(db, source)

            repository.saveLastOpenedChannel(older)
            repository.saveLastOpenedChannel(newer)
            db.database.channelQueries.upsertChannelVisit("nmb", "4", 100)
            db.database.channelQueries.upsertChannelVisit("nmb", "5", 200)

            assertEquals(listOf("5", "4"), repository.getRecentChannels("nmb").first().map { it.id })
            assertEquals(listOf("5"), repository.getRecentChannels("nmb", limit = 1).first().map { it.id })
            assertEquals("Newer", repository.getLastOpenedChannel()?.name)

            repository.saveLastOpenedChannel(null)
            assertNull(repository.getLastOpenedChannel())
        }
    }

    @Test
    fun fetchChannelsSkipsFreshCacheAndForcesWhenRequested() = runBlocking {
        TestDb().use { db ->
            val source = TestSource(id = "nmb", channels = listOf(channel("4", "综合版")))
            val cache = SqlDelightSourceCache(db.database)
            val freshness = CacheFreshnessStore(db.database)
            val repository = repository(db, source, cache, freshness)

            cache.saveChannels(listOf(channel("4", "综合版").toEntity()))
            freshness.markFresh(CacheFreshnessStore.channelCatalog("nmb"))

            assertTrue(repository.fetchChannels("nmb").isSuccess)
            assertEquals(0, source.fetchChannelsCalls)

            assertTrue(repository.fetchChannels("nmb", forceRefresh = true).isSuccess)
            assertEquals(1, source.fetchChannelsCalls)
            assertTrue(freshness.isFresh(CacheFreshnessStore.channelCatalog("nmb"), DefaultCachePolicyProvider().policy("nmb", ai.saniou.thread.domain.cache.CacheResource.CHANNEL_CATALOG)))
        }
    }

    @Test
    fun fetchChannelsSurfacesUnknownSourceAndConnectorFailures() = runBlocking {
        TestDb().use { db ->
            val failing = TestSource(
                id = "nmb",
                fetchChannels = { Result.failure(IllegalStateException("HTTP 503")) },
            )
            val repository = repository(db, failing)

            val unknown = repository.fetchChannels("unknown")
            assertTrue(unknown.isFailure)
            assertTrue(unknown.exceptionOrNull() is IllegalArgumentException)

            val failed = repository.fetchChannels("nmb", forceRefresh = true)
            assertEquals("HTTP 503", failed.exceptionOrNull()?.message)
            assertEquals(1, failing.fetchChannelsCalls)
        }
    }

    private fun repository(
        db: TestDb,
        source: TestSource,
        cache: SqlDelightSourceCache = SqlDelightSourceCache(db.database),
        freshness: CacheFreshnessStore = CacheFreshnessStore(db.database),
    ) = ChannelRepositoryImpl(
        db = db.database,
        sourceCatalog = TestSourceCatalog(
            descriptors = listOf(SourceDescriptor("nmb", SourceType.NMB, "NMB")),
            sources = listOf(source),
        ),
        cache = cache,
        refreshCoordinator = ImmediateRefreshCoordinator(),
        cachePolicyProvider = DefaultCachePolicyProvider(),
        freshnessStore = freshness,
    )

    private fun channel(id: String, name: String) = Channel(
        id = id,
        name = name,
        displayName = name,
        description = "description",
        descriptionText = null,
        groupId = "group",
        groupName = "Group",
        sourceName = "NMB",
        sourceId = "nmb",
        sort = 0,
        topicCount = 1,
        postCount = 2,
        autoDelete = 0,
    )
}
