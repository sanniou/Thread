package ai.saniou.thread

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
    ) = ShellBootstrapCoordinator(
        dependencies = ShellBootstrapDependencies(
            readerScheduler = scheduler,
            backgroundRefreshBridge = bridge,
            fallbackRefresh = fallbackRefresh,
            observeInboxSummary = { summary },
            notificationService = service,
            notificationTexts = TestNotificationTexts,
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

    private class FakeNotificationService : SystemNotificationService {
        val sent = mutableListOf<Sent>()

        override fun isAvailable(): Boolean = true

        override fun notify(
            title: String,
            body: String,
            deepLink: String?,
            notificationId: String,
        ): Boolean {
            sent += Sent(title, body, deepLink, notificationId)
            return true
        }
    }

    private data class Sent(
        val title: String,
        val body: String,
        val deepLink: String?,
        val notificationId: String,
    )
}
