package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.inbox.NotificationSyncReport
import ai.saniou.thread.domain.inbox.NotificationSyncState
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.NotificationConnector
import ai.saniou.thread.domain.model.inbox.NotificationItem
import ai.saniou.thread.domain.model.inbox.NotificationPage
import ai.saniou.thread.feature.inbox.InboxDayBucket
import ai.saniou.thread.feature.inbox.InboxFilterKind
import ai.saniou.thread.feature.inbox.InboxServerReadException
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Inbox adapter: chip -> repository filter mapping, real totals/counts, actor
 * and absolute-time mapping, and the source mute writes.
 */
class DomainInboxDependenciesTest {

    private val now = 1_700_100_000_000L

    @Test
    fun eachChipMapsToARealRepositoryFilter() = runTest {
        val paging = FakeInboxPaging()
        val dependencies = dependencies(paging)
        val token = PageToken("inbox-token")

        dependencies.loadPage(InboxFilterKind.All, PageAnchor.Start, limit = 50).getOrThrow()
        dependencies.loadPage(
            InboxFilterKind.Unread,
            PageAnchor.After(token),
            limit = 50,
        ).getOrThrow()
        dependencies.loadPage(InboxFilterKind.Mentions, PageAnchor.Start, limit = 50).getOrThrow()
        dependencies.loadPage(InboxFilterKind.System, PageAnchor.Start, limit = 50).getOrThrow()

        assertEquals(
            listOf(
                InboxFilter() to PageAnchor.Start,
                InboxFilter(unreadOnly = true) to PageAnchor.After(token),
                InboxFilter(kind = InboxKind.MENTION) to PageAnchor.Start,
                InboxFilter(systemOnly = true) to PageAnchor.Start,
            ),
            paging.filterCalls,
        )
        // The adapter must bind the token to the same fingerprint the repository
        // derives, otherwise every append would be rejected as stale.
        assertEquals(
            LocalPagingQueries.inbox(InboxFilter()),
            paging.requestCalls.first().queryFingerprint,
        )
        assertEquals(50, paging.requestCalls.first().limit)
    }

    @Test
    fun pageCarriesRepositoryTotalsCountsAndMappedRows() = runTest {
        val token = PageToken("inbox-token")
        val paging = FakeInboxPaging(
            page = Page(
                items = listOf(event(id = "m1", actor = "岛民甲")),
                next = token,
                totalItems = 81,
            ),
            counts = InboxFilterCounts(all = 81, unread = 40, mentions = 3, system = 2),
        )
        val dependencies = dependencies(paging)

        val page = dependencies.loadPage(
            InboxFilterKind.All,
            PageAnchor.Start,
            limit = 50,
        ).getOrThrow()

        assertEquals(81, page.totalCount)
        assertEquals(token, page.nextToken)
        assertTrue(page.hasMore)
        assertEquals(81, page.counts.all)
        assertEquals(40, page.counts.unread)
        val item = page.items.single()
        assertEquals("岛民甲", item.actorName)
        assertEquals("A岛", item.sourceName)
        assertEquals("刚刚", item.timeLabel)
        assertTrue(item.absoluteTimeLabel.isNotBlank())
        assertTrue(item.canOpenContent)
    }

    @Test
    fun markAllReadUsesTheActiveChipFilterPerSource() = runTest {
        val inbox = FakeInboxRepository()
        val paging = FakeInboxPaging(unreadSourceIds = listOf("nmb", "tieba"))
        val dependencies = dependencies(paging, inbox = inbox)

        dependencies.markAllRead(InboxFilterKind.Unread).getOrThrow()

        // One local write per real unread source; the chip filter is preserved.
        assertEquals(
            listOf(
                InboxFilter(unreadOnly = true, sourceId = "nmb"),
                InboxFilter(unreadOnly = true, sourceId = "tieba"),
            ),
            inbox.markAllReadFilters,
        )
        assertEquals(listOf(InboxFilter(unreadOnly = true)), paging.unreadSourceIdFilters)
    }

    @Test
    fun markReadWritesLocallyThenAsksTheSourcesNotificationConnector() = runTest {
        val inbox = FakeInboxRepository()
        val connector = FakeNotificationConnector("discourse")
        val dependencies = dependencies(
            paging = FakeInboxPaging(),
            inbox = inbox,
            registry = registry("discourse", connector),
        )

        dependencies.markRead("discourse:notif:9001", "discourse").getOrThrow()

        assertEquals(listOf("discourse:notif:9001" to true), inbox.markReadCalls)
        assertEquals(listOf("9001"), connector.markedIds)
        assertEquals(0, connector.markAllCalls)
    }

    @Test
    fun aSourceWithoutANotificationConnectorStaysLocalAndClaimsNoServerSync() = runTest {
        val inbox = FakeInboxRepository()
        val sourcesOnly = ai.saniou.thread.domain.source.DefaultConnectorRegistry(
            sources = setOf(inboxSource("tieba", "贴吧", supportsNotifications = false)),
        )
        val dependencies = dependencies(
            paging = FakeInboxPaging(),
            inbox = inbox,
            registry = sourcesOnly,
        )

        // Tieba exposes no mark-read endpoint in the reference client, so this must be a
        // plain local write: no connector call, no server-failure report pretending one.
        dependencies.markRead("tieba:reply:1", "tieba").getOrThrow()
        dependencies.markAllRead(InboxFilterKind.All).getOrThrow()

        assertEquals(listOf("tieba:reply:1" to true), inbox.markReadCalls)
    }

    @Test
    fun aServerReadFailureKeepsTheLocalWriteAndNamesTheServerCall() = runTest {
        val inbox = FakeInboxRepository()
        val connector = FakeNotificationConnector("discourse", failMarkRead = true)
        val dependencies = dependencies(
            paging = FakeInboxPaging(),
            inbox = inbox,
            registry = registry("discourse", connector),
        )

        val error = assertFailsWith<InboxServerReadException> {
            dependencies.markRead("discourse:notif:9001", "discourse").getOrThrow()
        }

        assertEquals("discourse", error.failures.single().sourceId)
        assertEquals("9001", error.failures.single().notificationId)
        assertEquals("server down", error.failures.single().message)
        // The local row was written before the connector was asked.
        assertEquals(listOf("discourse:notif:9001" to true), inbox.markReadCalls)
    }

    @Test
    fun markAllReadReportsTheFailingSourceAndRetryOnlyTouchesTheServer() = runTest {
        val inbox = FakeInboxRepository()
        val ok = FakeNotificationConnector("nmb")
        val failing = FakeNotificationConnector("tieba", failMarkAll = true)
        val dependencies = dependencies(
            paging = FakeInboxPaging(unreadSourceIds = listOf("nmb", "tieba")),
            inbox = inbox,
            registry = registry("nmb" to ok, "tieba" to failing),
        )

        val error = assertFailsWith<InboxServerReadException> {
            dependencies.markAllRead(InboxFilterKind.All).getOrThrow()
        }

        assertEquals(listOf("tieba"), error.failures.map { it.sourceId })
        assertEquals(1, ok.markAllCalls)
        assertEquals(1, failing.markAllCalls)
        // Both local writes happened, including the source whose server failed.
        assertEquals(2, inbox.markAllReadFilters.size)
        assertEquals(
            setOf("nmb", "tieba"),
            inbox.markAllReadFilters.mapNotNull { it.sourceId }.toSet(),
        )

        // The retry is server-only: no additional local write.
        failing.failMarkAll = false
        dependencies.retryServerRead(error.failures.single()).getOrThrow()
        assertEquals(2, failing.markAllCalls)
        assertEquals(2, inbox.markAllReadFilters.size)
    }

    @Test
    fun aLocalRowWithoutAServerNotificationStaysLocalOnly() = runTest {
        val inbox = FakeInboxRepository()
        val connector = FakeNotificationConnector("tieba")
        val dependencies = dependencies(
            paging = FakeInboxPaging(),
            inbox = inbox,
            registry = registry("tieba", connector),
        )

        dependencies.markRead("tieba:reply:1", "tieba").getOrThrow()

        assertEquals(listOf("tieba:reply:1" to true), inbox.markReadCalls)
        assertTrue(connector.markedIds.isEmpty())
    }

    @Test
    fun dayBucketsComeFromTheRealTimestamp() {
        val zone = TimeZone.UTC
        val now = LocalDateTime(2026, 12, 6, 12, 0).toInstant(zone).toEpochMilliseconds()

        assertEquals(
            InboxDayBucket.Today,
            inboxDayBucket(now, now - 60 * 60 * 1_000L, zone),
        )
        assertEquals(
            InboxDayBucket.Yesterday,
            inboxDayBucket(now, now - 25 * 60 * 60 * 1_000L, zone),
        )
        assertEquals(
            InboxDayBucket.Earlier,
            inboxDayBucket(now, now - 50 * 60 * 60 * 1_000L, zone),
        )
        // A timestamp ahead of the host clock is today, not a fabricated bucket.
        assertEquals(
            InboxDayBucket.Today,
            inboxDayBucket(now, now + 60 * 60 * 1_000L, zone),
        )
    }

    @Test
    fun muteSourcesJoinTheCatalogWithStoredPreferences() = runTest {
        val paging = FakeInboxPaging(mutedSourceIds = setOf("tieba"))
        val dependencies = dependencies(paging)

        val sources = dependencies.muteSources().getOrThrow()

        assertEquals(listOf("nmb", "tieba"), sources.map { it.sourceId })
        assertEquals(listOf("A岛", "贴吧"), sources.map { it.name })
        assertEquals(listOf(false, true), sources.map { it.muted })
    }

    @Test
    fun setSourceMutedWritesThroughTheRepository() = runTest {
        val inbox = FakeInboxRepository()
        val dependencies = dependencies(FakeInboxPaging(), inbox = inbox)

        dependencies.setSourceMuted("nmb", muted = true).getOrThrow()

        assertEquals(listOf("nmb" to true), inbox.muteCalls)
    }

    private fun dependencies(
        paging: FakeInboxPaging,
        inbox: FakeInboxRepository = FakeInboxRepository(),
        registry: ai.saniou.thread.domain.source.ConnectorRegistry? = null,
    ) = DomainInboxDependencies(
        inboxRepository = inbox,
        sourceRepository = InboxFakeSourceRepository(sources()),
        inboxPaging = paging,
        registry = registry,
        nowMs = { now },
    )

    private fun registry(
        sourceId: String,
        connector: NotificationConnector,
    ): ai.saniou.thread.domain.source.ConnectorRegistry = registry(sourceId to connector)

    private fun registry(
        vararg connectors: Pair<String, NotificationConnector>,
    ): ai.saniou.thread.domain.source.ConnectorRegistry = DefaultConnectorRegistry(
        sources = connectors.mapTo(mutableSetOf()) { (sourceId, _) ->
            inboxSource(sourceId, sourceId, supportsNotifications = true)
        },
        notificationConnectors = connectors.mapTo(mutableSetOf()) { it.second },
    )

    @Test
    fun withoutASyncPortThePageHasNoSyncStatus() {
        assertNull(dependencies(FakeInboxPaging()).sync)
    }

    @Test
    fun syncPortReportsTheRealLastRunAndRunsOnePass() = runTest {
        val sync = FakeNotificationInboxSync(
            initial = NotificationSyncState(
                running = false,
                lastSuccessAt = Instant.fromEpochMilliseconds(now - 180_000),
                lastFailureAt = Instant.fromEpochMilliseconds(now - 60_000),
                lastReport = NotificationSyncReport(
                    syncedSourceIds = setOf("healthy"),
                    upsertedEvents = 5,
                    failures = mapOf("discourse" to "401"),
                ),
            ),
        )
        val dependencies = DomainInboxDependencies(
            inboxRepository = FakeInboxRepository(),
            sourceRepository = InboxFakeSourceRepository(sources()),
            inboxPaging = FakeInboxPaging(),
            notificationSync = sync,
            nowMs = { now },
        )

        val port = requireNotNull(dependencies.sync)
        val status = port.status.first()

        assertEquals(false, status.running)
        assertEquals("3 分钟前", status.lastSuccessLabel)
        assertEquals("discourse: 401", status.failureMessage)
        assertEquals(5, status.upserted)
        assertEquals("同步失败：discourse: 401", status.statusLabel)

        port.syncNow().getOrThrow()
        assertEquals(1, sync.calls)
    }

    @Test
    fun syncStatusAsksForThePortOnlyAfterASyncActuallyRan() = runTest {
        val dependencies = DomainInboxDependencies(
            inboxRepository = FakeInboxRepository(),
            sourceRepository = InboxFakeSourceRepository(sources()),
            inboxPaging = FakeInboxPaging(),
            notificationSync = FakeNotificationInboxSync(),
            nowMs = { now },
        )

        val status = requireNotNull(dependencies.sync).status.first()

        assertEquals(false, status.running)
        assertNull(status.lastSuccessLabel)
        assertNull(status.failureMessage)
        assertEquals("尚未同步", status.statusLabel)
    }

    private fun event(id: String, actor: String?) = InboxEvent(
        id = id,
        kind = InboxKind.MENTION,
        sourceId = "nmb",
        title = "有人提到了你",
        summary = "摘要",
        reference = ContentReference(
            kind = ContentReferenceKind.TOPIC,
            id = "42",
            sourceId = "nmb",
            canonicalUrl = "https://nmb.example/t/42",
        ),
        occurredAt = Instant.fromEpochMilliseconds(now - 1_000),
        actorName = actor,
    )

    private fun sources(): List<Source> = listOf(inboxSource("nmb", "A岛"), inboxSource("tieba", "贴吧"))
}

private fun inboxSource(
    id: String,
    name: String,
    supportsNotifications: Boolean = false,
): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities =
        SourceCapabilities(supportsNotifications = supportsNotifications)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "登录")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class InboxFakeSourceRepository(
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

private class FakeInboxPaging(
    private val page: Page<InboxEvent> = Page(items = emptyList(), totalItems = 0),
    private val counts: InboxFilterCounts = InboxFilterCounts(),
    private val mutedSourceIds: Set<String> = emptySet(),
    private val unreadSourceIds: List<String> = listOf("nmb"),
) : InboxPagingRepository {
    val filterCalls = mutableListOf<Pair<InboxFilter, PageAnchor>>()
    val requestCalls = mutableListOf<PageRequest>()
    val unreadSourceIdFilters = mutableListOf<InboxFilter>()

    override suspend fun getInboxPage(
        filter: InboxFilter,
        request: PageRequest,
    ): Result<Page<InboxEvent>> {
        filterCalls += filter to request.anchor
        requestCalls += request
        return Result.success(page)
    }

    override suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int): InboxPage =
        error("the inbox must not read offset pages")

    override suspend fun getInboxFilterCounts(): InboxFilterCounts = counts

    override suspend fun getUnreadSourceIds(filter: InboxFilter): List<String> {
        unreadSourceIdFilters += filter
        return unreadSourceIds
    }

    override fun observeMutedSourceIds(): Flow<Set<String>> = flowOf(mutedSourceIds)

    override suspend fun getInboxEvent(id: String): InboxEvent? = page.items.firstOrNull { it.id == id }
}

private class FakeInboxRepository : InboxRepository {
    val markAllReadFilters = mutableListOf<InboxFilter>()
    val markReadCalls = mutableListOf<Pair<String, Boolean>>()
    val muteCalls = mutableListOf<Pair<String, Boolean>>()

    override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> =
        flowOf(PagingData.empty())

    override fun observeSummary(): Flow<InboxSummary> = flowOf(InboxSummary())

    override suspend fun upsert(event: InboxEvent) = Unit

    override suspend fun markRead(id: String, read: Boolean) {
        markReadCalls += id to read
    }

    override suspend fun markAllRead(filter: InboxFilter) {
        markAllReadFilters += filter
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) {
        muteCalls += sourceId to muted
    }

    override suspend fun delete(id: String) = Unit
}

private class FakeNotificationConnector(
    override val sourceId: String,
    var failMarkRead: Boolean = false,
    var failMarkAll: Boolean = false,
) : NotificationConnector {
    val markedIds = mutableListOf<String>()
    var markAllCalls: Int = 0

    override suspend fun getNotifications(page: Int, limit: Int): Result<NotificationPage> =
        Result.failure(UnsupportedOperationException("not part of this test"))

    override suspend fun getRecentNotifications(
        limit: Int,
        silent: Boolean,
    ): Result<NotificationPage> = Result.failure(UnsupportedOperationException("not part of this test"))

    override suspend fun markRead(id: String?): Result<Unit> {
        if (failMarkRead) return Result.failure(IllegalStateException("server down"))
        if (id != null) markedIds += id
        return Result.success(Unit)
    }

    override suspend fun markAllRead(): Result<Unit> {
        markAllCalls += 1
        return if (failMarkAll) {
            Result.failure(IllegalStateException("server down"))
        } else {
            Result.success(Unit)
        }
    }

    override suspend fun unreadCount(): Result<Int> = Result.success(0)
}

private class FakeNotificationInboxSync(
    initial: NotificationSyncState = NotificationSyncState(),
) : NotificationInboxSync {
    private val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<NotificationSyncState> = mutableState
    var calls: Int = 0

    override fun start() = Unit

    override fun stop() = Unit

    override suspend fun syncNow(): NotificationSyncReport {
        calls += 1
        mutableState.value = mutableState.value.copy(running = false)
        return mutableState.value.lastReport ?: NotificationSyncReport()
    }
}
