package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxSourceCount
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.wiring.DomainWorkbenchHomeFeed
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DomainWorkbenchHomeFeedTest {

    @Test
    fun unreadSourcesJoinTheCatalogAndSkipZeroOrUnknownCounts() = runTest {
        val feed = DomainWorkbenchHomeFeed(
            sourceRepository = FakeSourceRepository(
                listOf(
                    fakeSource("tieba", "贴吧"),
                    fakeSource("nmb", "A岛"),
                ),
            ),
            inboxRepository = FakeInboxRepository(
                InboxSummary(
                    sourceCounts = listOf(
                        InboxSourceCount("tieba", total = 9, unread = 4, muted = false),
                        InboxSourceCount("nmb", total = 3, unread = 0, muted = false),
                        InboxSourceCount("gone", total = 2, unread = 2, muted = false),
                    ),
                ),
            ),
        )

        val unread = feed.observeUnreadSources().first()

        assertEquals(listOf("tieba"), unread.map { it.sourceId })
        assertEquals(4, unread.single().unread)
        assertEquals("贴吧", unread.single().name)
        assertEquals(ThreadSourceV2.Tieba, unread.single().source)
    }

    @Test
    fun discoveriesUseCatalogNamesAndCapabilitySubtitles() = runTest {
        val feed = DomainWorkbenchHomeFeed(
            sourceRepository = FakeSourceRepository(
                listOf(
                    fakeSource(
                        id = "tieba",
                        name = "贴吧",
                        capabilities = SourceCapabilities(
                            supportsSearch = true,
                            supportsTopicCreation = true,
                            supportsReplies = true,
                        ),
                    ),
                    fakeSource(
                        id = "nmb",
                        name = "A岛",
                        capabilities = SourceCapabilities(
                            supportsSearch = false,
                            supportsTopicCreation = false,
                            supportsReplies = false,
                        ),
                    ),
                ),
            ),
            inboxRepository = FakeInboxRepository(InboxSummary()),
        )

        val discoveries = feed.observeDiscoveries().first()

        assertEquals(listOf("tieba", "nmb"), discoveries.map { it.id })
        assertEquals(ThreadSourceV2.Tieba, discoveries.first().source)
        assertTrue(discoveries.first().detail.contains("搜索"))
        assertTrue(discoveries.last().detail.isNotBlank())
        assertEquals(0, discoveries.first().count)
    }

    @Test
    fun activityComesFromTheActivityCenterSnapshot() = runTest {
        val activity = FakeActivityCenterRepository(
            ActivityCenterSnapshot(
                items = listOf(
                    ActivityItem(
                        id = "a1",
                        kind = ActivityKind.REFRESH,
                        state = ActivityState.ACTION_REQUIRED,
                        title = "需要重新登录",
                        summary = "会话已过期",
                        occurredAtEpochMillis = 0L,
                        sourceId = "tieba",
                    ),
                    ActivityItem(
                        id = "a2",
                        kind = ActivityKind.DRAFT,
                        state = ActivityState.COMPLETED,
                        title = "草稿已保存",
                        summary = "",
                        occurredAtEpochMillis = 0L,
                        sourceId = "nmb",
                    ),
                ),
            ),
        )
        val feed = DomainWorkbenchHomeFeed(
            sourceRepository = FakeSourceRepository(
                listOf(fakeSource("tieba", "贴吧"), fakeSource("nmb", "A岛")),
            ),
            inboxRepository = FakeInboxRepository(InboxSummary()),
            activityCenterRepository = activity,
            nowMs = { 10_000L },
        )

        val rows = feed.observeActivity().first()

        assertEquals(listOf("a1", "a2"), rows.map { it.id })
        assertTrue(rows.first().unread)
        assertTrue(rows.first().meta.contains("贴吧"))
        assertTrue(!rows.last().unread)
        assertTrue(rows.last().meta.contains("A岛"))
    }

    @Test
    fun continueReadingStaysEmptyAndRefreshOnlyReReadsRealSources() = runTest {
        val sources = FakeSourceRepository(listOf(fakeSource("tieba", "贴吧")))
        val inbox = FakeInboxRepository(InboxSummary())
        val feed = DomainWorkbenchHomeFeed(sources, inbox)

        assertTrue(feed.observeContinueReading().first().isEmpty())

        feed.refresh()

        assertEquals(1, sources.availableQueries)
        assertEquals(1, inbox.summaryQueries)
    }
}

private fun fakeSource(
    id: String,
    name: String,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): Source = FakeSource(id, name, capabilities)

private class FakeSource(
    override val id: String,
    override val name: String,
    override val capabilities: SourceCapabilities,
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = name)

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used"))
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class FakeSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    var availableQueries: Int = 0
        private set

    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> {
        availableQueries++
        return sources
    }

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class FakeInboxRepository(
    private val summary: InboxSummary,
) : InboxRepository {
    var summaryQueries: Int = 0
        private set

    override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> =
        flowOf(PagingData.empty())

    override fun observeSummary(): Flow<InboxSummary> {
        summaryQueries++
        return flowOf(summary)
    }

    override suspend fun upsert(event: InboxEvent) = Unit
    override suspend fun markRead(id: String, read: Boolean) = Unit
    override suspend fun markAllRead(filter: InboxFilter) = Unit
    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) = Unit
    override suspend fun delete(id: String) = Unit
}

private class FakeActivityCenterRepository(
    private val snapshot: ActivityCenterSnapshot,
) : ActivityCenterRepository {
    override fun observe(): Flow<ActivityCenterSnapshot> = flowOf(snapshot)
    override suspend fun clearCompletedActions() = Unit
}
