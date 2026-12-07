package ai.saniou.thread

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.NotificationCategory
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.domain.inbox.NotificationSyncReport
import ai.saniou.thread.domain.inbox.NotificationSyncState
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ShellBootstrapCoordinatorTest {

    @Test
    fun startIsIdempotent() = runTest {
        val scheduler = FakeReaderScheduler()
        val bridge = FakeBridge()
        val holder = coordinator(backgroundScope, scheduler = scheduler, bridge = bridge)

        holder.start()
        holder.start()

        assertEquals(1, scheduler.startCount)
        assertEquals(1, bridge.startCount)
    }

    @Test
    fun stopIsIdempotent() = runTest {
        val scheduler = FakeReaderScheduler()
        val bridge = FakeBridge()
        val holder = coordinator(backgroundScope, scheduler = scheduler, bridge = bridge)

        holder.start()
        holder.stop()
        holder.stop()

        assertEquals(1, scheduler.stopCount)
        assertEquals(1, bridge.stopCount)
    }

    @Test
    fun stopWithoutStartIsANoOp() = runTest {
        val scheduler = FakeReaderScheduler()
        val bridge = FakeBridge()
        val holder = coordinator(backgroundScope, scheduler = scheduler, bridge = bridge)

        holder.stop()

        assertEquals(0, scheduler.startCount)
        assertEquals(0, scheduler.stopCount)
        assertEquals(0, bridge.startCount)
        assertEquals(0, bridge.stopCount)
    }

    @Test
    fun startStartsSchedulerAndPlatformBridge() = runTest {
        val scheduler = FakeReaderScheduler()
        val bridge = FakeBridge()
        val holder = coordinator(backgroundScope, scheduler = scheduler, bridge = bridge)

        holder.start()

        assertEquals(1, scheduler.startCount)
        assertEquals(1, bridge.startCount)
    }

    @Test
    fun firstUnreadEmissionNeverNotifies() = runTest {
        val summary = MutableStateFlow(InboxSummary(unread = 3))
        val notifications = FakeNotificationService()
        val holder = coordinator(backgroundScope, summary = summary, service = notifications)

        holder.start()
        runCurrent()

        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun notifiesOnlyWhenUnreadIncreasesAndTracksDelta() = runTest {
        val summary = MutableStateFlow(InboxSummary(unread = 0))
        val notifications = FakeNotificationService()
        val holder = coordinator(backgroundScope, summary = summary, service = notifications)

        holder.start()
        runCurrent()

        summary.value = InboxSummary(unread = 2)
        runCurrent()
        assertEquals(1, notifications.sent.size)
        assertEquals("multiple-2", notifications.sent.first().body)

        summary.value = InboxSummary(unread = 5)
        runCurrent()
        assertEquals(2, notifications.sent.size)
        assertEquals("multiple-3", notifications.sent.last().body)

        summary.value = InboxSummary(unread = 6)
        runCurrent()
        assertEquals(3, notifications.sent.size)
        assertEquals("single", notifications.sent.last().body)

        // No increase and then a decrease never notify.
        summary.value = InboxSummary(unread = 6)
        runCurrent()
        summary.value = InboxSummary(unread = 4)
        runCurrent()
        assertEquals(3, notifications.sent.size)
    }

    @Test
    fun nullNotificationServiceSkipsNotificationsButStillStartsRefresh() = runTest {
        val scheduler = FakeReaderScheduler()
        val bridge = FakeBridge()
        val summary = MutableStateFlow(InboxSummary(unread = 0))
        val holder = coordinator(
            backgroundScope,
            scheduler = scheduler,
            bridge = bridge,
            summary = summary,
            service = null,
        )

        holder.start()
        runCurrent()
        summary.value = InboxSummary(unread = 9)
        runCurrent()

        assertEquals(1, scheduler.startCount)
        assertEquals(1, bridge.startCount)
    }

    @Test
    fun fallbackBridgeRefreshesImmediatelyAndOnInterval() = runTest {
        var refreshes = 0
        val scheduler = FakeReaderScheduler()
        val holder = coordinator(
            backgroundScope,
            scheduler = scheduler,
            bridge = null,
            fallbackRefresh = { refreshes += 1 },
            intervalMillis = 1_000L,
        )

        holder.start()
        runCurrent()
        assertEquals(1, scheduler.startCount)
        assertEquals(1, refreshes)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(2, refreshes)
    }

    @Test
    fun startAndStopNotificationSyncOnce() = runTest {
        val scheduler = FakeReaderScheduler()
        val bridge = FakeBridge()
        val sync = FakeNotificationSync()
        val holder = coordinator(
            backgroundScope,
            scheduler = scheduler,
            bridge = bridge,
            notificationSync = sync,
        )

        holder.start()
        holder.start()
        assertEquals(1, sync.startCount)
        assertEquals(0, sync.stopCount)

        holder.stop()
        holder.stop()
        assertEquals(1, sync.stopCount)
    }

    @Test
    fun unavailableNotificationServiceIsSkipped() = runTest {
        val summary = MutableStateFlow(InboxSummary(unread = 0))
        val notifications = FakeNotificationService(available = false)
        val holder = coordinator(backgroundScope, summary = summary, service = notifications)

        holder.start()
        runCurrent()
        summary.value = InboxSummary(unread = 1)
        runCurrent()

        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun throwingNotificationServiceDoesNotStopLaterNotifications() = runTest {
        val summary = MutableStateFlow(InboxSummary(unread = 0))
        val notifications = FakeNotificationService(failOnNotify = true)
        val holder = coordinator(backgroundScope, summary = summary, service = notifications)

        holder.start()
        runCurrent()
        summary.value = InboxSummary(unread = 1)
        runCurrent()
        summary.value = InboxSummary(unread = 2)
        runCurrent()

        assertEquals(2, notifications.attempts)
        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun coalescesOneSyncPassIntoOneNotificationWithTheTotalDelta() = runTest {
        val summary = MutableSharedFlow<InboxSummary>(replay = 1)
        summary.emit(InboxSummary(unread = 0))
        val notifications = FakeNotificationService()
        val holder = coordinator(
            backgroundScope,
            summary = summary,
            service = notifications,
            notificationCoalesceMillis = 1_000L,
        )

        holder.start()
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(0, notifications.sent.size)

        // A sync pass writes its rows one at a time; the debounce folds the burst
        // into one notification carrying the total increase.
        summary.emit(InboxSummary(unread = 1))
        advanceTimeBy(100L)
        summary.emit(InboxSummary(unread = 3))
        advanceTimeBy(1_000L)
        runCurrent()

        assertEquals(1, notifications.sent.size)
        assertEquals("multiple-3", notifications.sent.single().body)
    }

    @Test
    fun stopCancelsTheNotificationCollector() = runTest {
        val summary = MutableStateFlow(InboxSummary(unread = 0))
        val notifications = FakeNotificationService()
        val holder = coordinator(backgroundScope, summary = summary, service = notifications)

        holder.start()
        runCurrent()
        holder.stop()

        summary.value = InboxSummary(unread = 4)
        runCurrent()

        assertEquals(0, notifications.sent.size)
    }

    private fun coordinator(
        scope: CoroutineScope,
        scheduler: ReaderRefreshScheduler = FakeReaderScheduler(),
        bridge: BackgroundRefreshBridge? = FakeBridge(),
        summary: Flow<InboxSummary> = MutableStateFlow(InboxSummary()),
        service: SystemNotificationService? = FakeNotificationService(),
        fallbackRefresh: suspend () -> Unit = {},
        intervalMillis: Long = ShellBootstrapDependencies.DEFAULT_REFRESH_INTERVAL_MILLIS,
        notificationSync: NotificationInboxSync? = null,
        notificationCoalesceMillis: Long = 0L,
    ) = ShellBootstrapCoordinator(
        dependencies = ShellBootstrapDependencies(
            readerScheduler = scheduler,
            backgroundRefreshBridge = bridge,
            fallbackRefresh = fallbackRefresh,
            observeInboxSummary = { summary },
            notificationService = service,
            notificationTexts = TestNotificationTexts,
            notificationSync = notificationSync,
            notificationCoalesceMillis = notificationCoalesceMillis,
            refreshIntervalMillis = intervalMillis,
        ),
        scope = scope,
    )

    private object TestNotificationTexts : ShellNotificationTextResolver {
        override suspend fun resolve(text: ShellNotificationText): String = when (text) {
            ShellNotificationText.InboxTitle -> "inbox"
            ShellNotificationText.SingleUnread -> "single"
            is ShellNotificationText.MultipleUnread -> "multiple-${text.delta}"
        }
    }

    private class FakeReaderScheduler : ReaderRefreshScheduler {
        override val state: StateFlow<ReaderSchedulerState> = MutableStateFlow(ReaderSchedulerState())
        var startCount = 0
        var stopCount = 0

        override fun start() {
            startCount += 1
        }

        override fun stop() {
            stopCount += 1
        }

        override suspend fun refreshDueNow(): ReaderRefreshReport = ReaderRefreshReport()
    }

    private class FakeBridge : BackgroundRefreshBridge {
        var startCount = 0
        var stopCount = 0

        override fun start() {
            startCount += 1
        }

        override fun stop() {
            stopCount += 1
        }
    }

    private class FakeNotificationService(
        private val available: Boolean = true,
        private val failOnNotify: Boolean = false,
    ) : SystemNotificationService {
        val sent = mutableListOf<Sent>()
        var attempts = 0

        override fun isAvailable(): Boolean = available

        override fun notify(
            title: String,
            body: String,
            deepLink: String?,
            notificationId: String,
            category: ai.saniou.coreui.platform.NotificationCategory,
        ): Boolean {
            attempts += 1
            if (failOnNotify) error("tray unavailable")
            sent += Sent(title, body, deepLink, notificationId, category)
            return true
        }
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

    private data class Sent(
        val title: String,
        val body: String,
        val deepLink: String?,
        val notificationId: String,
        val category: NotificationCategory,
    )
}
