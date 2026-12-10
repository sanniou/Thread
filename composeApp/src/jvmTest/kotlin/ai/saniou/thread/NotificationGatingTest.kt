package ai.saniou.thread.app

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.NotificationCategory
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.InboxRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.inbox.NotificationSyncReport
import ai.saniou.thread.domain.inbox.NotificationSyncState
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.settings.NotificationDelivery
import ai.saniou.thread.domain.model.settings.NotificationPreferenceCategory
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.feature.app.NOTIFICATION_COALESCE_MILLIS
import ai.saniou.thread.feature.app.shellBootstrapDependencies
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * The notification gate is only worth anything if it is the gate production runs.
 *
 * Every coordinator here is built through [shellBootstrapDependencies] — the same
 * production wiring `ThreadApp` uses — and the two store-backend tests run the real
 * [InboxRepositoryImpl] so "the OS surface is suppressed" is proven without also
 * suppressing the inbox row the sync writes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationGatingTest {

    @Test
    fun deliveryOffSuppressesTheOsNotificationButSyncStillStarts() = runTest {
        val summary = MutableStateFlow(InboxSummary())
        val notifications = RecordingNotificationService()
        val sync = FakeNotificationSync()
        val coordinator = coordinator(
            summary = summary,
            service = notifications,
            sync = sync,
            preferences = NotificationPreferences(delivery = NotificationDelivery.OFF),
        )

        coordinator.start()
        runCurrent()
        // The production wiring debounces the first (empty) summary; consume it as the
        // baseline so the value below is a real delta instead of the priming emission.
        settle()
        summary.value = InboxSummary(unread = 2, unreadByKind = mapOf(InboxKind.REPLY to 2))
        settle()

        assertEquals(0, notifications.sent.size)
        assertEquals(1, sync.startCount)
        assertEquals(0, sync.stopCount)
    }

    @Test
    fun inAppDeliveryAlsoSuppressesTheOsNotification() = runTest {
        val summary = MutableStateFlow(InboxSummary())
        val notifications = RecordingNotificationService()
        val coordinator = coordinator(
            summary = summary,
            service = notifications,
            preferences = NotificationPreferences(delivery = NotificationDelivery.IN_APP),
        )

        coordinator.start()
        runCurrent()
        // The production wiring debounces the first (empty) summary; consume it as the
        // baseline so the value below is a real delta instead of the priming emission.
        settle()
        summary.value = InboxSummary(unread = 1, unreadByKind = mapOf(InboxKind.MENTION to 1))
        settle()

        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun aDisabledCategorySuppressesOnlyItsOwnDelta() = runTest {
        val summary = MutableStateFlow(InboxSummary())
        val notifications = RecordingNotificationService()
        val coordinator = coordinator(
            summary = summary,
            service = notifications,
            preferences = NotificationPreferences(
                disabledCategories = setOf(NotificationPreferenceCategory.LIKE),
            ),
        )

        coordinator.start()
        runCurrent()
        // The production wiring debounces the first (empty) summary; consume it as the
        // baseline so the value below is a real delta instead of the priming emission.
        settle()
        summary.value = InboxSummary(unread = 3, unreadByKind = mapOf(InboxKind.LIKE to 3))
        settle()
        assertEquals(0, notifications.sent.size)

        summary.value = InboxSummary(
            unread = 5,
            unreadByKind = mapOf(InboxKind.LIKE to 3, InboxKind.REPLY to 2),
        )
        settle()

        assertEquals(1, notifications.sent.size)
        assertEquals(NotificationCategory.Inbox, notifications.sent.single().category)
    }

    @Test
    fun chatDeltaUsesTheChatChannelWhenItsCategoryIsEnabled() = runTest {
        val summary = MutableStateFlow(InboxSummary())
        val notifications = RecordingNotificationService()
        val coordinator = coordinator(summary = summary, service = notifications)

        coordinator.start()
        runCurrent()
        // The production wiring debounces the first (empty) summary; consume it as the
        // baseline so the value below is a real delta instead of the priming emission.
        settle()
        summary.value = InboxSummary(unread = 1, unreadByKind = mapOf(InboxKind.CHAT to 1))
        settle()

        assertEquals(NotificationCategory.Chat, notifications.sent.single().category)
    }

    @Test
    fun aggregateOnlySummaryStillNotifiesUnderSystemDelivery() = runTest {
        val summary = MutableStateFlow(InboxSummary())
        val notifications = RecordingNotificationService()
        val coordinator = coordinator(summary = summary, service = notifications)

        coordinator.start()
        runCurrent()
        // The production wiring debounces the first (empty) summary; consume it as the
        // baseline so the value below is a real delta instead of the priming emission.
        settle()
        summary.value = InboxSummary(unread = 2)
        settle()

        assertEquals(1, notifications.sent.size)
    }

    /**
     * Production path, real store: the sync writes an unread row while delivery is OFF.
     * The row must land in the repository (the inbox still shows it) and the OS surface
     * must stay silent. Flipping the preference on the same running coordinator then lets
     * the next delta notify, which proves the silence above was the gate and not a dead
     * collector.
     */
    @Test
    fun deliveryGateSuppressesTheOsSurfaceWhileTheRealSyncStillStoresTheRow() = runBlocking {
        val store = TestStore()
        val inbox = InboxRepositoryImpl(store.database)
        val preferences = MutableStateFlow(NotificationPreferences(delivery = NotificationDelivery.OFF))
        val notifications = RecordingNotificationService()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val sync = RowWritingSync(inbox, scope)
        val coordinator = ShellBootstrapCoordinator(
            dependencies = shellBootstrapDependencies(
                readerScheduler = FakeReaderScheduler(),
                notificationSync = sync,
                inboxSummary = { inbox.observeSummary() },
                notificationPreferences = { preferences },
                notificationService = notifications,
                backgroundRefreshBridge = FakeBridge(),
                fallbackRefresh = {},
                notificationTexts = Texts,
            ),
            scope = scope,
        )
        try {
            coordinator.start()
            // start() asks the sync for its first pass; the row is written by the sync.
            awaitUntil("the sync row is stored") { inbox.observeSummary().first().unread == 1 }
            delay(COALESCE_SETTLE_MILLIS)
            assertEquals(0, notifications.sent.size, "OFF must not paint an OS notification")

            // Same coordinator, preference flipped to the OS surface.
            preferences.value = NotificationPreferences.Default
            delay(100)
            sync.write("2", InboxKind.REPLY)
            awaitUntil("the allowed delta notifies") { notifications.sent.size == 1 }
            assertEquals(2, inbox.observeSummary().first().unread)
        } finally {
            coordinator.stop()
            scope.cancel()
            store.close()
        }
    }

    /**
     * Category gate on the same production path: a LIKE delta that is switched off never
     * reaches the OS, but it is still stored; re-enabling the category lets the next LIKE
     * delta through.
     */
    @Test
    fun disabledCategoryGateSuppressesTheOsSurfaceWhileTheRealSyncStillStoresTheRow() = runBlocking {
        val store = TestStore()
        val inbox = InboxRepositoryImpl(store.database)
        val preferences = MutableStateFlow(
            NotificationPreferences(disabledCategories = setOf(NotificationPreferenceCategory.LIKE)),
        )
        val notifications = RecordingNotificationService()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val sync = RowWritingSync(inbox, scope, InboxKind.LIKE)
        val coordinator = ShellBootstrapCoordinator(
            dependencies = shellBootstrapDependencies(
                readerScheduler = FakeReaderScheduler(),
                notificationSync = sync,
                inboxSummary = { inbox.observeSummary() },
                notificationPreferences = { preferences },
                notificationService = notifications,
                backgroundRefreshBridge = FakeBridge(),
                fallbackRefresh = {},
                notificationTexts = Texts,
            ),
            scope = scope,
        )
        try {
            coordinator.start()
            awaitUntil("the like row is stored") {
                inbox.observeSummary().first().unreadByKind[InboxKind.LIKE] == 1
            }
            delay(COALESCE_SETTLE_MILLIS)
            assertEquals(0, notifications.sent.size, "a disabled category must not notify")

            preferences.value = NotificationPreferences.Default
            delay(100)
            sync.write("2", InboxKind.LIKE)
            awaitUntil("the enabled category notifies") { notifications.sent.size == 1 }
            assertTrue(inbox.observeSummary().first().unreadByKind[InboxKind.LIKE] == 2)
        } finally {
            coordinator.stop()
            scope.cancel()
            store.close()
        }
    }

    private fun TestScope.coordinator(
        summary: Flow<InboxSummary> = MutableStateFlow(InboxSummary()),
        service: SystemNotificationService,
        sync: NotificationInboxSync? = null,
        preferences: NotificationPreferences = NotificationPreferences.Default,
    ) = ShellBootstrapCoordinator(
        dependencies = shellBootstrapDependencies(
            readerScheduler = FakeReaderScheduler(),
            notificationSync = sync,
            inboxSummary = { summary },
            notificationPreferences = { flowOf(preferences) },
            notificationService = service,
            backgroundRefreshBridge = FakeBridge(),
            fallbackRefresh = {},
            notificationTexts = Texts,
        ),
        scope = backgroundScope,
    )

    /** The production wiring debounces a sync burst; virtual time has to pass it. */
    private fun TestScope.settle() {
        advanceTimeBy(NOTIFICATION_COALESCE_MILLIS + 1)
        runCurrent()
    }

    /** In-memory product database: the same schema and repository the app runs. */
    private class TestStore : AutoCloseable {
        private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val database: Database

        init {
            Database.Schema.synchronous().create(driver)
            database = createDatabase(driver)
        }

        override fun close() = driver.close()
    }

    private suspend fun awaitUntil(what: String, condition: suspend () -> Boolean) {
        withTimeout(10_000) {
            while (!condition()) delay(25)
        }
    }

    private object Texts : ShellNotificationTextResolver {
        override suspend fun resolve(text: ShellNotificationText): String = when (text) {
            ShellNotificationText.InboxTitle -> "inbox"
            ShellNotificationText.SingleUnread -> "single"
            is ShellNotificationText.MultipleUnread -> "multiple-${text.delta}"
        }
    }

    private class RecordingNotificationService : SystemNotificationService {
        val sent = mutableListOf<Sent>()

        override fun isAvailable(): Boolean = true

        override fun notify(
            title: String,
            body: String,
            deepLink: String?,
            notificationId: String,
            category: NotificationCategory,
        ): Boolean {
            sent += Sent(title, body, deepLink, notificationId, category)
            return true
        }
    }

    private data class Sent(
        val title: String,
        val body: String,
        val deepLink: String?,
        val notificationId: String,
        val category: NotificationCategory,
    )

    /**
     * Stands in for the server sync's first pass: `start()` writes the row the production
     * `DefaultNotificationInboxSync` would write, through the same repository port.
     */
    private class RowWritingSync(
        private val inbox: InboxRepository,
        private val scope: CoroutineScope,
        private val firstKind: InboxKind = InboxKind.REPLY,
    ) : NotificationInboxSync {
        override val state: StateFlow<NotificationSyncState> = MutableStateFlow(NotificationSyncState())

        override fun start() {
            scope.launch { write("1", firstKind) }
        }

        override fun stop() = Unit

        override suspend fun syncNow(): NotificationSyncReport = NotificationSyncReport()

        suspend fun write(id: String, kind: InboxKind) {
            inbox.upsertSynced(
                InboxEvent(
                    id = "discussion:notif:$id",
                    kind = kind,
                    sourceId = "discourse",
                    title = "row $id",
                    summary = "summary $id",
                    reference = null,
                    occurredAt = Clock.System.now(),
                ),
            )
        }
    }

    private class FakeReaderScheduler : ReaderRefreshScheduler {
        override val state: StateFlow<ReaderSchedulerState> = MutableStateFlow(ReaderSchedulerState())
        override fun start() = Unit
        override fun stop() = Unit
        override suspend fun refreshDueNow(): ReaderRefreshReport = ReaderRefreshReport()
    }

    private class FakeBridge : BackgroundRefreshBridge {
        override fun start() = Unit
        override fun stop() = Unit
    }

    private class FakeNotificationSync : NotificationInboxSync {
        override val state: StateFlow<NotificationSyncState> = MutableStateFlow(NotificationSyncState())
        var startCount = 0
        var stopCount = 0
        override fun start() {
            startCount += 1
        }

        override fun stop() {
            stopCount += 1
        }

        override suspend fun syncNow(): NotificationSyncReport = NotificationSyncReport()
    }

    private companion object {
        /** Real-time margin past the debounce window (the store path cannot use virtual time). */
        const val COALESCE_SETTLE_MILLIS = 1_500L
    }
}
