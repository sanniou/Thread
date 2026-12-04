package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.feed.FeedRefreshReport
import ai.saniou.thread.domain.model.feed.SourceFeedFailure
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.repository.ChannelRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedRepositoryImplTest {
    @Test
    fun refreshTimelineAggregatesSourcesReaderAndSocialAndExcludesFailures() = runBlocking {
        val alpha = TestSource(
            id = "alpha",
            name = "Alpha",
            capabilitiesValue = SourceCapabilities(supportsFeedAggregation = true),
        )
        val beta = TestSource(
            id = "beta",
            name = "Beta",
            capabilitiesValue = SourceCapabilities(supportsFeedAggregation = true),
        )
        val gamma = TestSource(
            id = "gamma",
            name = "Gamma",
            capabilitiesValue = SourceCapabilities(supportsFeedAggregation = false),
        )
        val channels = RecordingChannelRepository(
            results = mapOf(
                "alpha" to Result.success(Unit),
                "beta" to Result.failure(IllegalStateException("HTTP 503")),
            )
        )
        val reader = RecordingReaderRepository(
            report = ReaderRefreshReport(
                refreshedSourceIds = setOf("feed"),
                failures = mapOf("broken-feed" to "timeout"),
            )
        )
        val social = RecordingSocialRepository(
            SocialRefreshReport(
                refreshedSourceIds = setOf("mastodon"),
                failures = mapOf("bsky" to "auth"),
            )
        )
        val repository = FeedRepositoryImpl(
            sourceRepository = StaticSourceRepository(listOf(alpha, beta, gamma)),
            readerRepository = reader,
            channelRepository = channels,
            socialRepository = social,
        )

        val report = repository.refreshTimeline()

        assertEquals(listOf("alpha", "beta"), channels.fetchCalls)
        assertEquals(setOf("alpha"), report.refreshedSourceIds)
        assertEquals(1, report.sourceFailures.size)
        assertEquals("HTTP 503", report.sourceFailures.single().message)
        assertEquals("Beta", report.sourceFailures.single().sourceName)
        assertEquals(setOf("feed"), report.refreshedReaderSourceIds)
        assertEquals(mapOf("broken-feed" to "timeout"), report.readerFailures)
        assertEquals(setOf("mastodon"), report.refreshedSocialSourceIds)
        assertEquals(mapOf("bsky" to "auth"), report.socialFailures)
        assertEquals(1, reader.refreshCalls)
        assertEquals(1, social.refreshCalls)
    }

    @Test
    fun selectedSourceIdsAndIncludeFlagsLimitRefreshWork() = runBlocking {
        val alpha = TestSource(
            id = "alpha",
            capabilitiesValue = SourceCapabilities(supportsFeedAggregation = true),
        )
        val beta = TestSource(
            id = "beta",
            capabilitiesValue = SourceCapabilities(supportsFeedAggregation = true),
        )
        val channels = RecordingChannelRepository()
        val reader = RecordingReaderRepository(report = ReaderRefreshReport())
        val social = RecordingSocialRepository(SocialRefreshReport())
        val repository = FeedRepositoryImpl(
            sourceRepository = StaticSourceRepository(listOf(alpha, beta)),
            readerRepository = reader,
            channelRepository = channels,
            socialRepository = social,
        )

        val report = repository.refreshTimeline(
            sourceIds = setOf("beta"),
            includeReader = false,
            includeSocial = false,
        )

        assertEquals(listOf("beta"), channels.fetchCalls)
        assertEquals(setOf("beta"), report.refreshedSourceIds)
        assertEquals(0, reader.refreshCalls)
        assertEquals(0, social.refreshCalls)
        assertTrue(report.readerFailures.isEmpty())
        assertTrue(report.socialFailures.isEmpty())
    }

    @Test
    fun unknownSourceProducesEmptyFeedFlowAndKnownSourceDelegates() = runBlocking {
        val alpha = TestSource(id = "alpha")
        val repository = FeedRepositoryImpl(
            sourceRepository = StaticSourceRepository(listOf(alpha)),
            readerRepository = RecordingReaderRepository(ReaderRefreshReport()),
            channelRepository = RecordingChannelRepository(),
            socialRepository = RecordingSocialRepository(SocialRefreshReport()),
        )

        assertTrue(repository.getFeed("missing", FeedType.CONCERN).toList().isEmpty())
        assertTrue(repository.getFeed("alpha", FeedType.CONCERN).toList().isEmpty())
        assertEquals(1, alpha.feedFlowCalls)
    }
}

private class StaticSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(page: Int, sourceIds: Set<String>?): Result<AggregatedFeedPage> =
        Result.success(AggregatedFeedPage(emptyList(), hasMore = false))

    override fun getAvailableSources(): List<Source> = sources
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)
    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class RecordingChannelRepository(
    private val results: Map<String, Result<Unit>> = emptyMap(),
) : ChannelRepository {
    val fetchCalls = mutableListOf<String>()

    override fun getChannels(sourceId: String): Flow<List<Channel>> = flowOf(emptyList())
    override fun getRecentChannels(sourceId: String, limit: Long): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(sourceId: String, forceRefresh: Boolean): Result<Unit> {
        fetchCalls += sourceId
        return results[sourceId] ?: Result.success(Unit)
    }

    override fun getChannelTopicsPaging(
        sourceId: String,
        channelId: String,
        isTimeline: Boolean,
        initialPage: Int,
    ): Flow<PagingData<Topic>> = emptyFlow()

    override fun getChannelName(sourceId: String, channelId: String): Flow<String?> = flowOf(null)
    override fun getChannelDetail(sourceId: String, channelId: String): Flow<Channel?> = flowOf(null)
    override suspend fun saveLastOpenedChannel(channel: Channel?) = Unit
    override suspend fun getLastOpenedChannel(): Channel? = null
    override suspend fun setFallbackMode(sourceId: String, channelId: String, enabled: Boolean) = Unit
}

private class RecordingReaderRepository(
    private val report: ReaderRefreshReport,
) : ReaderRepository {
    var refreshCalls = 0
    override fun getAllFeedSources(): Flow<List<FeedSource>> = flowOf(emptyList())
    override suspend fun getFeedSource(id: String): FeedSource? = null
    override suspend fun addFeedSource(feedSource: FeedSource) = unsupportedUnit()
    override suspend fun updateFeedSource(feedSource: FeedSource) = unsupportedUnit()
    override suspend fun deleteFeedSource(id: String) = unsupportedUnit()
    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> = unsupported()
    override suspend fun getArticle(id: String): Article? = null
    override suspend fun markArticleAsRead(id: String, isRead: Boolean) = unsupportedUnit()
    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) = unsupportedUnit()
    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> = unsupported()
    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> =
        unsupported()

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage = unsupported()

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.paging.Page<ai.saniou.thread.domain.model.reader.ArticleWithSource>> =
        error("these fakes only exercise the legacy offset page")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = unsupported()


    override suspend fun refreshAllFeeds(): ReaderRefreshReport {
        refreshCalls += 1
        return report
    }

    override suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean): Result<Unit> =
        unsupported()

    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> =
        unsupported()

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> = unsupported()

    private fun <T> unsupported(): T = error("not used")
    private fun unsupportedUnit(): Unit = error("not used")
}

private class RecordingSocialRepository(
    private val report: SocialRefreshReport,
) : SocialRepository {
    var refreshCalls = 0
    override fun observeSources(): Flow<List<SocialSourceDescriptor>> = flowOf(emptyList())
    override suspend fun getSources(): List<SocialSourceDescriptor> = emptyList()
    override fun getTimeline(sourceIds: Set<String>?, query: String): Flow<PagingData<SocialPost>> =
        emptyFlow()

    override suspend fun getCachedPosts(sourceIds: Set<String>?, limit: Long, offset: Long): List<SocialPost> =
        emptyList()

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? = null
    override suspend fun upsertSource(descriptor: SocialSourceDescriptor, accessToken: String?) = Unit
    override suspend fun removeSource(sourceId: String) = Unit

    override suspend fun refresh(sourceIds: Set<String>?, direction: CursorDirection): SocialRefreshReport {
        refreshCalls += 1
        return report
    }

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> = unsupported()

    private fun <T> unsupported(): T = error("not used")
}
