package ai.saniou.thread.feature

import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavCodec
import ai.saniou.thread.feature.shell.WorkbenchNavPersister
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchNavTextStore
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.reduceWorkbenchNav
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * The persister is the only place that decides when navigation reaches the disk.
 * Virtual-time tests pin the debounce contract: dragging/typing must not write per
 * change, and quitting inside the debounce window must still save.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkbenchNavPersisterTest {

    private class RecordingStore(private var failuresLeft: Int = 0) : WorkbenchNavTextStore {
        val writes = mutableListOf<String>()
        private var content: String? = null

        override fun read(): String? = content

        override fun write(encoded: String) {
            if (failuresLeft > 0) {
                failuresLeft -= 1
                error("disk busy")
            }
            writes += encoded
            content = encoded
        }
    }

    private fun navState(threadId: String): WorkbenchNavState = reduceWorkbenchNav(
        WorkbenchNavState(),
        WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", threadId)),
    )

    private fun homeStackKeys(raw: String): List<String> =
        WorkbenchNavCodec.decode(raw)
            .stackFor(WorkbenchDestination.Home)
            .map { it.key }

    @Test
    fun rapidChangesCollapseIntoOneWriteOfTheNewestState() = runTest {
        val store = RecordingStore()
        val persister = WorkbenchNavPersister(this, store, debounceMillis = 500)

        persister.submit(navState("1"))
        advanceTimeBy(100)
        persister.submit(navState("2"))
        advanceTimeBy(100)
        persister.submit(navState("3"))
        advanceTimeBy(100)
        assertTrue(store.writes.isEmpty(), "a drag/keystroke burst must not write")

        advanceTimeBy(500)
        runCurrent()

        assertEquals(1, store.writes.size)
        assertEquals(
            listOf("home", "thread:source=tieba:thread=3"),
            homeStackKeys(store.writes.single()),
        )
    }

    @Test
    fun identicalStateIsNotRewritten() = runTest {
        val store = RecordingStore()
        val persister = WorkbenchNavPersister(this, store, debounceMillis = 10)
        val state = navState("7")

        persister.submit(state)
        advanceTimeBy(20)
        runCurrent()
        persister.submit(state)
        advanceTimeBy(20)
        runCurrent()

        assertEquals(1, store.writes.size)
    }

    @Test
    fun flushWritesPendingStateWithoutWaitingForTheDebounce() = runTest {
        val store = RecordingStore()
        val persister = WorkbenchNavPersister(this, store, debounceMillis = 5_000)

        persister.submit(navState("42"))
        persister.flush()

        assertEquals(1, store.writes.size)
        assertEquals(
            listOf("home", "thread:source=tieba:thread=42"),
            homeStackKeys(store.writes.single()),
        )
        // Nothing is left scheduled, so a second flush is a no-op.
        persister.flush()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(1, store.writes.size)
    }

    @Test
    fun failedWriteIsRetriedByTheNextSubmit() = runTest {
        val flaky = RecordingStore(failuresLeft = 1)
        val persister = WorkbenchNavPersister(this, flaky, debounceMillis = 10)

        persister.submit(navState("1"))
        advanceTimeBy(20)
        runCurrent()
        assertTrue(flaky.writes.isEmpty(), "a failed write must not be recorded as written")

        persister.submit(navState("2"))
        advanceTimeBy(20)
        runCurrent()
        assertEquals(1, flaky.writes.size)
        assertEquals(
            listOf("home", "thread:source=tieba:thread=2"),
            homeStackKeys(flaky.writes.single()),
        )
    }

    @Test
    fun restoreReadsWhatThePersisterWrote() = runTest {
        val store = RecordingStore()
        val persister = WorkbenchNavPersister(this, store, debounceMillis = 10)
        val state = navState("99")

        persister.submit(state)
        advanceTimeBy(20)
        runCurrent()

        val raw = assertNotNull(store.read())
        assertEquals(
            state.stackFor(WorkbenchDestination.Home),
            WorkbenchNavCodec.decode(raw).stackFor(WorkbenchDestination.Home),
        )
    }
}
