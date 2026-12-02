package ai.saniou.thread

import ai.saniou.thread.app.WorkspaceSessionDependencies
import ai.saniou.thread.app.WorkspaceSessionStateHolder
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceSessionStateHolderTest {

    @Test
    fun initialStateHasNoSession() = runTest {
        val harness = Harness(backgroundScope)

        assertNull(harness.state.session)
        assertNull(harness.state.forumSourceId)
    }

    @Test
    fun startObservesPersistedSessionUpdates() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()

        val restored = WorkspaceSession(destination = WorkspaceDestination.READER)
        harness.sessions.flow.value = restored
        runCurrent()

        assertEquals(restored, harness.state.session)
    }

    @Test
    fun forumSourceIsSyncedIntoTheSessionOnStart() = runTest {
        val harness = Harness(backgroundScope, forumSource = "tieba")
        harness.holder.start()
        runCurrent()

        assertEquals("tieba", harness.state.forumSourceId)
        assertEquals("tieba", harness.sessions.flow.value.forumSourceId)
        assertEquals(NOW, harness.sessions.flow.value.updatedAtEpochMillis)
    }

    @Test
    fun nullForumSourceIsMirroredWithoutTouchingTheSession() = runTest {
        val harness = Harness(backgroundScope, forumSource = null)
        harness.holder.start()
        runCurrent()

        harness.source.value = "nmb"
        runCurrent()
        assertEquals("nmb", harness.sessions.flow.value.forumSourceId)

        harness.source.value = null
        runCurrent()
        assertNull(harness.state.forumSourceId)
        // A null source is not a reset: the persisted source is left as-is.
        assertEquals("nmb", harness.sessions.flow.value.forumSourceId)
    }

    @Test
    fun changeDestinationClearsLastContentAndStampsTheClock() = runTest {
        val reference = topicReference(id = "t1")
        val harness = Harness(
            backgroundScope,
            initialSession = WorkspaceSession(
                destination = WorkspaceDestination.FORUM,
                lastContent = reference,
            ),
        )

        harness.holder.changeDestination(WorkspaceDestination.READER)
        runCurrent()

        val session = harness.sessions.flow.value
        assertEquals(WorkspaceDestination.READER, session.destination)
        assertNull(session.lastContent)
        assertEquals(NOW, session.updatedAtEpochMillis)
    }

    @Test
    fun dropRestoredContentClearsOnlyTheMatchingReference() = runTest {
        val matching = topicReference(id = "t1")
        val harness = Harness(
            backgroundScope,
            initialSession = WorkspaceSession(lastContent = matching),
        )

        harness.holder.dropRestoredContent(matching)
        runCurrent()
        assertNull(harness.sessions.flow.value.lastContent)
    }

    @Test
    fun dropRestoredContentKeepsADifferentReference() = runTest {
        val persisted = topicReference(id = "t1")
        val harness = Harness(
            backgroundScope,
            initialSession = WorkspaceSession(lastContent = persisted),
        )

        harness.holder.dropRestoredContent(topicReference(id = "t2"))
        runCurrent()
        assertEquals(persisted, harness.sessions.flow.value.lastContent)
    }

    @Test
    fun stopCancelsSessionCollection() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()
        val observed = WorkspaceSession(destination = WorkspaceDestination.READER)
        harness.sessions.flow.value = observed
        runCurrent()
        assertEquals(observed, harness.state.session)

        harness.holder.stop()
        harness.sessions.flow.value = WorkspaceSession(destination = WorkspaceDestination.FEED)
        runCurrent()

        // The collector is cancelled, so the last observed session is frozen.
        assertEquals(observed, harness.state.session)
    }

    private class Harness(
        scope: CoroutineScope,
        forumSource: String? = null,
        initialSession: WorkspaceSession = WorkspaceSession(),
    ) {
        val sessions = FakeWorkspaceSessionRepository(initialSession)
        val source = MutableStateFlow(forumSource)
        val holder = WorkspaceSessionStateHolder(
            dependencies = WorkspaceSessionDependencies(
                sessions = sessions,
                observeForumSourceId = { source },
                now = { NOW },
            ),
            scope = scope,
        )

        val state get() = holder.state.value
    }

    private companion object {
        const val NOW = 4242L

        fun topicReference(id: String) = RestorableContentReference(
            kind = RestorableContentKind.TOPIC,
            id = id,
            sourceId = "source-a",
            workspace = WorkspaceDestination.FORUM,
        )
    }
}

private class FakeWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {
    val flow = MutableStateFlow(initial)

    override fun observe() = flow
    override suspend fun get() = flow.value
    override suspend fun save(session: WorkspaceSession) {
        flow.value = session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        flow.value = transform(flow.value)
    }
}
