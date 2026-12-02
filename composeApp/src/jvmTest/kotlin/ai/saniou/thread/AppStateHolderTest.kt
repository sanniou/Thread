package ai.saniou.thread

import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.thread.app.AppShellEvent
import ai.saniou.thread.app.AppShellState
import ai.saniou.thread.app.AppStateHolder
import ai.saniou.thread.app.ChallengeDependencies
import ai.saniou.thread.app.ChallengeStateHolder
import ai.saniou.thread.app.ShellAmbientDependencies
import ai.saniou.thread.app.ShellAmbientStateHolder
import ai.saniou.thread.app.ShellBootstrapCoordinator
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.app.ShellNotificationText
import ai.saniou.thread.app.ShellNotificationTextResolver
import ai.saniou.thread.app.WorkspaceSessionDependencies
import ai.saniou.thread.app.WorkspaceSessionStateHolder
import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Locks the thin-facade wiring: the combined [AppShellState] and the routing of every
 * [AppShellEvent] to the concern holder that owns it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppStateHolderTest {

    @Test
    fun initialStateIsTheEmptyShell() = runTest {
        val harness = Harness(backgroundScope)
        runCurrent()

        val state = harness.holder.state.value
        assertNull(state.session)
        assertNull(state.forumSourceId)
        assertNull(state.challenge)
        assertEquals(AppearancePreferences(), state.appearance)
        assertEquals(ActivityCenterSnapshot(), state.activity)
    }

    @Test
    fun combinesSessionSourceAppearanceAndActivity() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()

        harness.sessions.flow.value = WorkspaceSession(destination = WorkspaceDestination.READER)
        harness.source.value = "tieba"
        harness.appearance.value = AppearancePreferences(themeMode = ThemeMode.DARK)
        runCurrent()

        val state = harness.holder.state.value
        assertEquals(WorkspaceDestination.READER, state.session?.destination)
        assertEquals("tieba", state.forumSourceId)
        assertEquals(ThemeMode.DARK, state.appearance.themeMode)
    }

    @Test
    fun destinationEventRoutesToTheSessionHolder() = runTest {
        val harness = Harness(backgroundScope)

        harness.holder.handle(AppShellEvent.DestinationChanged(WorkspaceDestination.FEED))
        runCurrent()

        assertEquals(WorkspaceDestination.FEED, harness.sessions.flow.value.destination)
    }

    @Test
    fun completeChallengeEventRoutesToTheChallengeHolder() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()
        harness.challenges.tryEmit(harness.challenge(sourceId = "source-a"))
        runCurrent()
        assertNotNull(harness.holder.state.value.challenge)

        harness.holder.handle(AppShellEvent.CompleteChallenge("cookie-jar"))
        runCurrent()

        assertEquals(listOf(Forwarded("source-a", true, "cookie-jar")), harness.forwarded)
        assertEquals(listOf(true), harness.results)
        assertNull(harness.holder.state.value.challenge)
    }

    @Test
    fun dismissChallengeEventRoutesToTheChallengeHolder() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()
        harness.challenges.tryEmit(harness.challenge())
        runCurrent()

        harness.holder.handle(AppShellEvent.DismissChallenge)
        runCurrent()

        assertEquals(listOf(false), harness.results)
        assertNull(harness.holder.state.value.challenge)
    }

    private class Harness(scope: CoroutineScope) {
        val sessions = FacadeFakeSessions()
        val source = MutableStateFlow<String?>(null)
        val appearance = MutableStateFlow(AppearancePreferences())
        val activity = MutableStateFlow(ActivityCenterSnapshot())
        val challenges = MutableSharedFlow<UiChallengeHandler.ChallengeRequest>(extraBufferCapacity = 8)
        val results = mutableListOf<Boolean>()
        val forwarded = mutableListOf<Forwarded>()

        private val sessionHolder = WorkspaceSessionStateHolder(
            WorkspaceSessionDependencies(
                sessions = sessions,
                observeForumSourceId = { source },
                now = { 0L },
            ),
            scope,
        )
        private val challengeHolder = ChallengeStateHolder(
            ChallengeDependencies(
                challengeEvents = challenges,
                forwardResult = { sourceId, success, cookies ->
                    forwarded += Forwarded(sourceId, success, cookies)
                },
            ),
            scope,
        )
        private val ambientHolder = ShellAmbientStateHolder(
            ShellAmbientDependencies(
                observeAppearance = { appearance },
                observeActivity = { activity },
            ),
            scope,
        )
        private val bootstrap = ShellBootstrapCoordinator(
            ShellBootstrapDependencies(
                readerScheduler = FacadeFakeScheduler(),
                backgroundRefreshBridge = FacadeFakeBridge,
                fallbackRefresh = {},
                observeInboxSummary = { MutableStateFlow(InboxSummary()) },
                notificationService = null,
                notificationTexts = FacadeNoTexts,
            ),
            scope,
        )

        val holder = AppStateHolder(
            sessionHolder = sessionHolder,
            challengeHolder = challengeHolder,
            ambientHolder = ambientHolder,
            bootstrapCoordinator = bootstrap,
            scope = scope,
        )

        fun challenge(sourceId: String = "source-a") = UiChallengeHandler.ChallengeRequest(
            sourceId = sourceId,
            url = "https://verify",
            onResult = { results += it },
        )
    }

    private data class Forwarded(val sourceId: String, val success: Boolean, val cookies: String?)

    private object FacadeNoTexts : ShellNotificationTextResolver {
        override suspend fun resolve(text: ShellNotificationText): String = ""
    }

    private object FacadeFakeBridge : BackgroundRefreshBridge {
        override fun start() = Unit
        override fun stop() = Unit
    }

    private class FacadeFakeScheduler : ReaderRefreshScheduler {
        override val state: StateFlow<ReaderSchedulerState> = MutableStateFlow(ReaderSchedulerState())
        override fun start() = Unit
        override fun stop() = Unit
        override suspend fun refreshDueNow(): ReaderRefreshReport = ReaderRefreshReport()
    }
}

private class FacadeFakeSessions(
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
