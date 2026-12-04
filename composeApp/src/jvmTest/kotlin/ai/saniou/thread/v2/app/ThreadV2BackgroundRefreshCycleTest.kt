package ai.saniou.thread.v2.app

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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadV2BackgroundRefreshCycleTest {

    @Test
    fun refreshOnceRunsEveryRealCollaboratorOnce() = runTest {
        val scheduler = FakeReaderScheduler()
        val sync = FakeNotificationSync()
        var tiebaRefreshes = 0
        val cycle = ThreadV2BackgroundRefreshCycle(
            readerScheduler = scheduler,
            notificationSync = sync,
            refreshTiebaInbox = { tiebaRefreshes += 1 },
        )

        cycle.refreshOnce()

        assertEquals(1, scheduler.refreshCount)
        assertEquals(1, sync.syncNowCount)
        assertEquals(1, tiebaRefreshes)
    }

    @Test
    fun refreshOnceToleratesMissingOptionalCollaborators() = runTest {
        val scheduler = FakeReaderScheduler()
        val cycle = ThreadV2BackgroundRefreshCycle(
            readerScheduler = scheduler,
            notificationSync = null,
            refreshTiebaInbox = null,
        )

        cycle.refreshOnce()

        assertEquals(1, scheduler.refreshCount)
    }

    @Test
    fun oneFailingCollaboratorDoesNotSkipTheOthers() = runTest {
        val scheduler = FakeReaderScheduler(failure = IllegalStateException("reader down"))
        val sync = FakeNotificationSync()
        var tiebaRefreshes = 0
        val cycle = ThreadV2BackgroundRefreshCycle(
            readerScheduler = scheduler,
            notificationSync = sync,
            refreshTiebaInbox = { tiebaRefreshes += 1 },
        )

        cycle.refreshOnce()

        assertEquals(1, sync.syncNowCount)
        assertEquals(1, tiebaRefreshes)
    }

    @Test
    fun fallbackBridgeTickRunsTheRealCycleOnceAndThenOnInterval() = runTest {
        val scheduler = FakeReaderScheduler()
        val sync = FakeNotificationSync()
        var tiebaRefreshes = 0
        val cycle = ThreadV2BackgroundRefreshCycle(
            readerScheduler = scheduler,
            notificationSync = sync,
            refreshTiebaInbox = { tiebaRefreshes += 1 },
        )
        val bootstrap = ShellBootstrapCoordinator(
            dependencies = ShellBootstrapDependencies(
                readerScheduler = scheduler,
                backgroundRefreshBridge = null,
                fallbackRefresh = { cycle.refreshOnce() },
                observeInboxSummary = { MutableStateFlow(InboxSummary()) },
                notificationService = null,
                notificationTexts = NoTexts,
                notificationSync = sync,
                refreshIntervalMillis = 1_000L,
            ),
            scope = backgroundScope,
        )

        bootstrap.start()
        runCurrent()

        // Scheduler start + the fallback's immediate tick. The cycle must not be
        // run twice for the same tick.
        assertEquals(1, sync.startCount)
        assertEquals(1, scheduler.refreshCount)
        assertEquals(1, sync.syncNowCount)
        assertEquals(1, tiebaRefreshes)

        advanceTimeBy(1_000L)
        runCurrent()

        assertEquals(2, scheduler.refreshCount)
        assertEquals(2, sync.syncNowCount)
        assertEquals(2, tiebaRefreshes)
    }

    private object NoTexts : ShellNotificationTextResolver {
        override suspend fun resolve(text: ShellNotificationText): String = ""
    }

    private class FakeReaderScheduler(
        private val failure: Throwable? = null,
    ) : ReaderRefreshScheduler {
        override val state: StateFlow<ReaderSchedulerState> = MutableStateFlow(ReaderSchedulerState())
        var refreshCount = 0

        override fun start() = Unit

        override fun stop() = Unit

        override suspend fun refreshDueNow(): ReaderRefreshReport {
            refreshCount += 1
            failure?.let { throw it }
            return ReaderRefreshReport()
        }
    }

    private class FakeNotificationSync : NotificationInboxSync {
        override val state: StateFlow<NotificationSyncState> = MutableStateFlow(NotificationSyncState())
        var startCount = 0
        var syncNowCount = 0

        override fun start() {
            startCount += 1
        }

        override fun stop() = Unit

        override suspend fun syncNow(): NotificationSyncReport {
            syncNowCount += 1
            return NotificationSyncReport()
        }
    }
}
