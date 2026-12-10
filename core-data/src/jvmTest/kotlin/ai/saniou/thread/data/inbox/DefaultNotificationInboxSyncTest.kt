package ai.saniou.thread.data.inbox

import ai.saniou.thread.data.repository.InboxRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.repository.TestSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.NotificationItem
import ai.saniou.thread.domain.model.inbox.NotificationPage
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.BookmarkConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.DraftConnector
import ai.saniou.thread.domain.source.FeedConnector
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.InviteConnector
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.NotificationConnector
import ai.saniou.thread.domain.source.PollVotingConnector
import ai.saniou.thread.domain.source.PostActionConnector
import ai.saniou.thread.domain.source.PostReactionConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.ReactionConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.SolvedConnector
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.domain.source.TopicTrackingConnector
import ai.saniou.thread.domain.source.UploadConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DefaultNotificationInboxSyncTest {
    @Test
    fun notificationMapsOnlyRealFields() {
        val item = NotificationItem(
            id = "42",
            typeId = 1,
            read = false,
            highPriority = true,
            createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
            topicId = "900",
            postNumber = 7,
            slug = "hello",
            title = "你好，世界",
            actorUsername = "alice",
            canonicalUrl = "https://forum.test/t/hello/900/7",
            data = mapOf("topic_title" to "payload title"),
        )

        val event = notificationToInboxEvent("discourse", "论坛", item)

        assertEquals("discourse:notif:42", event.id)
        assertEquals("discourse", event.sourceId)
        // 1 = Discourse "mentioned".
        assertEquals(InboxKind.MENTION, event.kind)
        assertEquals("你好，世界", event.title)
        // The notification payload carries no body, so no summary is invented.
        assertEquals("", event.summary)
        assertEquals("alice", event.actorName)
        assertEquals(Instant.fromEpochMilliseconds(1_700_000_000_000), event.occurredAt)
        assertNull(event.readAt)
        assertEquals(2, event.priority)
        val reference = requireNotNull(event.reference)
        assertEquals(ContentReferenceKind.TOPIC, reference.kind)
        assertEquals("900", reference.id)
        assertEquals("discourse", reference.sourceId)
        assertEquals("https://forum.test/t/hello/900/7", reference.canonicalUrl)
    }

    @Test
    fun unknownTypeFallsBackToSystemAndReadRowGetsReadAt() {
        val event = notificationToInboxEvent(
            sourceId = "discourse",
            sourceName = "论坛",
            item = NotificationItem(
                id = "7",
                typeId = 9_999,
                read = true,
                createdAt = Instant.fromEpochMilliseconds(5),
                topicId = null,
            ),
        )

        assertEquals(InboxKind.SYSTEM, event.kind)
        assertEquals(Instant.fromEpochMilliseconds(5), event.readAt)
        assertTrue(event.isRead)
        // No topic id in the payload means no content reference and no guessed link.
        assertNull(event.reference)
        assertNull(event.actorName)
        assertEquals(0, event.priority)
        // The title falls back to an honest label instead of the notification id.
        assertEquals("论坛 通知", event.title)
    }

    @Test
    fun documentedTypesMapToTheirKinds() {
        assertEquals(
            InboxKind.REPLY,
            inboxKindForNotificationType(2),
        )
        assertEquals(
            InboxKind.SUBSCRIPTION_UPDATE,
            inboxKindForNotificationType(9),
        )
        assertEquals(
            InboxKind.MENTION,
            inboxKindForNotificationType(29),
        )
        // 5 = liked, 19 = liked_consolidated: both are a real like on the reader's post.
        assertEquals(InboxKind.LIKE, inboxKindForNotificationType(5))
        assertEquals(InboxKind.LIKE, inboxKindForNotificationType(19))
        // 25 = reaction: it is a real emoji response, but not the same claim as a like.
        assertEquals(InboxKind.REACTION, inboxKindForNotificationType(25))
        assertEquals(InboxKind.BOOST, inboxKindForNotificationType(43))
        assertEquals(InboxKind.BOOKMARK_REMINDER, inboxKindForNotificationType(24))
        // Chat ids map to their own kind; 40 is chat_watched_thread, not following_replied.
        assertEquals(InboxKind.MENTION, inboxKindForNotificationType(32))
        assertEquals(InboxKind.CHAT, inboxKindForNotificationType(30))
        assertEquals(InboxKind.CHAT, inboxKindForNotificationType(31))
        assertEquals(InboxKind.CHAT, inboxKindForNotificationType(33))
        assertEquals(InboxKind.CHAT, inboxKindForNotificationType(40))
    }

    @Test
    fun repeatedRunsAreIdempotentAndKeepOlderRows() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            var page = pageOf(
                notification("1", typeId = 1, topicId = "100"),
                notification("2", typeId = 2, topicId = "101"),
            )
            val connector = FakeNotificationConnector("discourse") { Result.success(page) }
            val sync = syncOf(repository, listOf(source("discourse")), mapOf("discourse" to connector))

            val first = sync.syncNow()
            assertEquals(2, first.upsertedEvents)
            assertEquals(setOf("discourse"), first.syncedSourceIds)
            assertEquals(30, connector.lastLimit)
            assertFalse(connector.lastSilent)
            assertEquals(2, repository.getInboxPage(InboxFilter(), 50, 0).total)

            // Second run over the same page: same two rows, no duplicates.
            val second = sync.syncNow()
            assertEquals(2, second.upsertedEvents)
            assertEquals(2, repository.getInboxPage(InboxFilter(), 50, 0).total)

            // A later page that no longer lists notification 2 must not delete it.
            page = pageOf(notification("1", typeId = 1, topicId = "100"))
            sync.syncNow()
            val all = repository.getInboxPage(InboxFilter(), limit = 50, offset = 0)
            assertEquals(2, all.total)
            assertEquals(
                listOf("discourse:notif:1", "discourse:notif:2"),
                all.items.map { it.id }.sorted(),
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun localReadAndMuteStateSurviveAResync() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            val connector = FakeNotificationConnector("discourse") {
                Result.success(
                    pageOf(
                        notification("1", typeId = 1, topicId = "100", read = false),
                        notification("2", typeId = 2, topicId = "101", read = false),
                    ),
                )
            }
            val sync = syncOf(repository, listOf(source("discourse")), mapOf("discourse" to connector))
            sync.syncNow()

            // The reader opens one row and mutes the whole source.
            repository.markRead("discourse:notif:1", read = true)
            repository.setSourceMuted("discourse", true)

            // The server still reports both rows unread, and now reports row 2 read.
            val second = FakeNotificationConnector("discourse") {
                Result.success(
                    pageOf(
                        notification("1", typeId = 1, topicId = "100", read = false),
                        notification("2", typeId = 2, topicId = "101", read = true),
                    ),
                )
            }
            syncOf(repository, listOf(source("discourse")), mapOf("discourse" to second))
                .syncNow()

            val rows = repository.getInboxPage(InboxFilter(includeMuted = true), 50, 0).items
            val read = rows.first { it.id == "discourse:notif:1" }
            // A locally read row is never moved back to unread by the server.
            assertTrue(read.isRead)
            assertTrue(read.muted)

            val serverRead = rows.first { it.id == "discourse:notif:2" }
            // A row that was unread locally follows the server's read flag.
            assertTrue(serverRead.isRead)
            // Muted stays muted even though the sync wrote muted = false.
            assertTrue(serverRead.muted)
        } finally {
            db.close()
        }
    }

    @Test
    fun oneFailingSourceDoesNotStopTheOthers() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            val broken = FakeNotificationConnector("broken") {
                Result.failure(IllegalStateException("401 Unauthorized"))
            }
            val healthy = FakeNotificationConnector("healthy") {
                Result.success(pageOf(notification("1", typeId = 2, topicId = "100")))
            }
            val sync = syncOf(
                repository = repository,
                sources = listOf(source("broken"), source("healthy")),
                connectors = mapOf("broken" to broken, "healthy" to healthy),
            )

            val report = sync.syncNow()

            assertEquals(setOf("healthy"), report.syncedSourceIds)
            assertEquals(1, report.upsertedEvents)
            assertEquals("401 Unauthorized", report.failures["broken"])
            val stored = repository.getInboxPage(InboxFilter(), 50, 0)
            assertEquals(listOf("healthy:notif:1"), stored.items.map { it.id })
        } finally {
            db.close()
        }
    }

    @Test
    fun sourceWithoutConnectorIsSkippedNotFailed() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            val sync = syncOf(
                repository = repository,
                sources = listOf(source("capability-without-connector")),
                connectors = emptyMap(),
            )

            val report = sync.syncNow()

            assertEquals(setOf("capability-without-connector"), report.skippedSourceIds)
            assertTrue(report.syncedSourceIds.isEmpty())
            assertFalse(report.hasFailures)
            assertEquals(0, repository.getInboxPage(InboxFilter(), 50, 0).total)
        } finally {
            db.close()
        }
    }

    @Test
    fun signedOutSourceIsSkipped() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            val connector = FakeNotificationConnector("discourse") {
                Result.success(pageOf(notification("1", typeId = 1, topicId = "100")))
            }
            val sync = DefaultNotificationInboxSync(
                sourceRepository = FakeSourceRepository(listOf(source("discourse"))),
                registry = FakeRegistry(mapOf("discourse" to connector)),
                inboxRepository = repository,
                isSignedIn = { false },
            )

            val report = sync.syncNow()

            assertEquals(setOf("discourse"), report.skippedSourceIds)
            assertEquals(0, connector.calls)
            assertFalse(report.hasFailures)
        } finally {
            db.close()
        }
    }

    @Test
    fun stateReportsRunningAndLastSuccess() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            val connector = FakeNotificationConnector("discourse") {
                Result.success(pageOf(notification("1", typeId = 1, topicId = "100")))
            }
            val clock = Instant.fromEpochMilliseconds(1_000)
            val sync = DefaultNotificationInboxSync(
                sourceRepository = FakeSourceRepository(listOf(source("discourse"))),
                registry = FakeRegistry(mapOf("discourse" to connector)),
                inboxRepository = repository,
                now = { clock },
            )

            assertFalse(sync.state.value.running)
            sync.syncNow()

            val state = sync.state.first()
            assertFalse(state.running)
            assertEquals(clock, state.lastAttemptAt)
            assertEquals(clock, state.lastSuccessAt)
            assertNull(state.lastFailureAt)
            assertEquals(1, state.lastReport?.upsertedEvents)
        } finally {
            db.close()
        }
    }

    @Test
    fun startRunsImmediatelyAndStopCancelsTheLoop() = runBlocking {
        val db = TestDb()
        try {
            val repository = InboxRepositoryImpl(db.database)
            val connector = FakeNotificationConnector("discourse") {
                Result.success(pageOf(notification("1", typeId = 1, topicId = "100")))
            }
            val sync = DefaultNotificationInboxSync(
                sourceRepository = FakeSourceRepository(listOf(source("discourse"))),
                registry = FakeRegistry(mapOf("discourse" to connector)),
                inboxRepository = repository,
                intervalMillis = 20,
                isSignedIn = { true },
            )

            sync.start()
            withTimeout(3_000) {
                while (connector.calls < 2) delay(5)
            }
            assertTrue(sync.state.value.lastAttemptAt != null)

            sync.stop()
            val afterStop = connector.calls
            delay(150)
            assertEquals(afterStop, connector.calls)
            assertFalse(sync.state.value.running)
        } finally {
            db.close()
        }
    }

    private fun syncOf(
        repository: InboxRepositoryImpl,
        sources: List<Source>,
        connectors: Map<String, NotificationConnector>,
    ): DefaultNotificationInboxSync = DefaultNotificationInboxSync(
        sourceRepository = FakeSourceRepository(sources),
        registry = FakeRegistry(connectors),
        inboxRepository = repository,
        isSignedIn = { true },
    )

    private fun source(id: String): Source = TestSource(
        id = id,
        capabilitiesValue = SourceCapabilities(supportsNotifications = true),
    )

    private fun notification(
        id: String,
        typeId: Int,
        topicId: String,
        read: Boolean = false,
    ): NotificationItem = NotificationItem(
        id = id,
        typeId = typeId,
        read = read,
        createdAt = Instant.fromEpochMilliseconds(1_000L + id.hashCode()),
        topicId = topicId,
        title = "topic $topicId",
        actorUsername = "actor$id",
    )

    private fun pageOf(vararg items: NotificationItem): NotificationPage = NotificationPage(
        items = items.toList(),
        total = items.size,
        unreadCount = items.count { !it.read },
    )
}

private class FakeNotificationConnector(
    override val sourceId: String,
    private val pageProvider: () -> Result<NotificationPage>,
) : NotificationConnector {
    var calls: Int = 0
    var lastLimit: Int = -1
    var lastSilent: Boolean = true

    override suspend fun getNotifications(page: Int, limit: Int): Result<NotificationPage> =
        Result.failure(UnsupportedOperationException("recent slice only"))

    override suspend fun getRecentNotifications(limit: Int, silent: Boolean): Result<NotificationPage> {
        calls += 1
        lastLimit = limit
        lastSilent = silent
        return pageProvider()
    }

    override suspend fun markRead(id: String?): Result<Unit> = Result.success(Unit)

    override suspend fun unreadCount(): Result<Int> = Result.success(0)
}

private class FakeSourceRepository(private val sources: List<Source>) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("no aggregate feed"))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class FakeRegistry(
    private val notifications: Map<String, NotificationConnector>,
) : ConnectorRegistry {
    override fun source(sourceId: String): Source? = null
    override fun search(sourceId: String): ForumSearchConnector? = null
    override fun userContent(sourceId: String): UserContentConnector? = null
    override fun posting(sourceId: String): PostingConnector? = null
    override fun login(sourceId: String): LoginConnector? = null
    override fun subComments(sourceId: String): SubCommentConnector? = null
    override fun reactions(sourceId: String): ReactionConnector? = null
    override fun userRelation(sourceId: String): UserRelationConnector? = null
    override fun forumDetail(sourceId: String): ForumDetailConnector? = null
    override fun topicHub(sourceId: String): TopicHubConnector? = null
    override fun report(sourceId: String): ReportConnector? = null
    override fun notifications(sourceId: String): NotificationConnector? = notifications[sourceId]
    override fun feed(sourceId: String): FeedConnector? = null
    override fun topicStream(sourceId: String): TopicStreamConnector? = null
    override fun pollVoting(sourceId: String): PollVotingConnector? = null
    override fun postReactions(sourceId: String): PostReactionConnector? = null
    override fun solved(sourceId: String): SolvedConnector? = null
    override fun topicTracking(sourceId: String): TopicTrackingConnector? = null
    override fun bookmarks(sourceId: String): BookmarkConnector? = null
    override fun userProfile(sourceId: String): UserProfileConnector? = null
    override fun invites(sourceId: String): InviteConnector? = null
    override fun drafts(sourceId: String): DraftConnector? = null
    override fun postActions(sourceId: String): PostActionConnector? = null
    override fun uploads(sourceId: String): UploadConnector? = null
}
