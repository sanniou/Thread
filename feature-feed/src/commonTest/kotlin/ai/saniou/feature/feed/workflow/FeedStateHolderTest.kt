package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.FeedRefreshReport
import ai.saniou.thread.domain.model.feed.SourceFeedFailure
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.workspace.FeedWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.refresh.RefreshStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FeedStateHolderTest {

    @Test
    fun initialLoadProjectsSourcesAndSelectsEverything() = runTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(
            testFeedSource("beta", "Beta"),
            testFeedSource("alpha", "Alpha"),
            testFeedSource("hidden", "Hidden", supportsFeedAggregation = false),
        )
        harness.socialRepository.sources.value = listOf(
            testSocialSource("social-1", "Zeta", "https://zeta.example.test/api"),
            testSocialSource("disabled", "Disabled", enabled = false),
        )

        val holder = harness.create(backgroundScope)
        runCurrent()

        val state = holder.state.value
        assertEquals(listOf("alpha", "beta"), state.sources.map { it.id })
        assertEquals(setOf("alpha", "beta"), state.selectedSourceIds)
        assertEquals(listOf("social-1"), state.socialSources.map { it.id })
        assertEquals("zeta.example.test", state.socialSources.single().host)
        assertEquals(setOf("social-1"), state.selectedSocialSourceIds)
    }

    @Test
    fun restoredExplicitSelectionIsApplied() = runTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(
            testFeedSource("alpha", "Alpha"),
            testFeedSource("beta", "Beta"),
        )
        harness.workspace.session.value = WorkspaceSession(
            feed = FeedWorkspaceState(
                selectedSourceIds = setOf("alpha"),
                hasExplicitSourceSelection = true,
                includeReader = false,
            ),
        )

        val holder = harness.create(backgroundScope)
        runCurrent()

        assertEquals(setOf("alpha"), holder.state.value.selectedSourceIds)
        assertFalse(holder.state.value.includeReader)
    }

    @Test
    fun togglingASourcePersistsAnExplicitSelection() = runTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(
            testFeedSource("alpha", "Alpha"),
            testFeedSource("beta", "Beta"),
        )
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(FeedContract.Event.ToggleSource("alpha"))
        runCurrent()

        assertEquals(setOf("beta"), holder.state.value.selectedSourceIds)
        val persisted = harness.workspace.session.value.feed
        assertTrue(persisted.hasExplicitSourceSelection)
        assertEquals(setOf("beta"), persisted.selectedSourceIds)
    }

    @Test
    fun timelineIsBuiltFromTheCurrentSelection() = runTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(
            testFeedSource("alpha", "Alpha"),
            testFeedSource("beta", "Beta"),
        )
        harness.socialRepository.sources.value = listOf(testSocialSource("social-1"))
        val holder = harness.create(backgroundScope)
        val paging = holder.state.value.timeline
        backgroundScope.launch { paging.collect {} }
        runCurrent()

        val initial = harness.feedRepository.timelineCalls.last()
        assertEquals(setOf("alpha", "beta"), initial.sourceIds)
        assertTrue(initial.includeReader)
        assertEquals(setOf("social-1"), initial.socialSourceIds)
        assertTrue(initial.includeSocial)

        holder.onEvent(FeedContract.Event.ToggleReader)
        runCurrent()

        val afterToggle = harness.feedRepository.timelineCalls.last()
        assertFalse(afterToggle.includeReader)
        assertTrue(harness.feedRepository.timelineCalls.size > 1)
        // Selection edits swap the pager *inside* the state flow instead of replacing it.
        assertSame(paging, holder.state.value.timeline)
    }

    @Test
    fun initialStateCarriesTheTimelinePagingFlow() = runTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(testFeedSource("alpha"))
        val holder = harness.create(backgroundScope)
        runCurrent()

        // The paging flow is one field of the state snapshot, not a parallel holder property.
        val paging = holder.state.value.timeline
        backgroundScope.launch { paging.collect {} }
        runCurrent()

        val call = harness.feedRepository.timelineCalls.last()
        assertEquals(setOf("alpha"), call.sourceIds)
        assertTrue(call.includeReader)
    }

    @Test
    fun unrelatedStateChangesKeepTheTimelineFlowIdentity() = runTest {
        val harness = FeedHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()
        val paging = holder.state.value.timeline

        holder.onEvent(FeedContract.Event.ListPositionChanged("feed", 2, 0))
        holder.onEvent(FeedContract.Event.MessageShown)

        assertSame(paging, holder.state.value.timeline)
    }

    @Test
    fun refreshReportsCountsAndRequestsPagingRefresh() = runTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(
            testFeedSource("alpha", "Alpha"),
            testFeedSource("beta", "Beta"),
        )
        harness.feedRepository.refreshHandler = {
            FeedRefreshReport(
                refreshedSourceIds = setOf("alpha"),
                sourceFailures = listOf(SourceFeedFailure("beta", "Beta", "boom")),
            )
        }
        val holder = harness.create(backgroundScope)
        val effects = mutableListOf<FeedContract.Effect>()
        backgroundScope.launch { holder.effects.collect { effects += it } }
        runCurrent()

        holder.onEvent(FeedContract.Event.Refresh)
        runCurrent()

        val call = harness.feedRepository.refreshCalls.single()
        assertEquals(setOf("alpha", "beta"), call.sourceIds)
        assertTrue(call.includeReader)
        assertEquals("refreshed 1, 1 failed", holder.state.value.message)
        assertFalse(holder.state.value.isRefreshing)
        assertEquals(1, effects.size)
        assertEquals(FeedContract.Effect.RefreshPaging, effects.single())
    }

    @Test
    fun refreshFailureUsesTheFailureCopy() = runTest {
        val harness = FeedHarness()
        harness.feedRepository.refreshHandler = {
            FeedRefreshReport(
                sourceFailures = listOf(SourceFeedFailure("alpha", "Alpha", "boom")),
            )
        }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(FeedContract.Event.Refresh)
        runCurrent()

        assertEquals("refresh failed: 1", holder.state.value.message)
    }

    @Test
    fun refreshIsIgnoredWhileOneIsRunning() = runTest {
        val harness = FeedHarness()
        val gate = CompletableDeferred<Unit>()
        harness.feedRepository.refreshHandler = {
            gate.await()
            FeedRefreshReport()
        }
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(FeedContract.Event.Refresh)
        runCurrent()
        holder.onEvent(FeedContract.Event.Refresh)
        runCurrent()

        assertEquals(1, harness.feedRepository.refreshCalls.size)

        gate.complete(Unit)
        runCurrent()
        assertFalse(holder.state.value.isRefreshing)
        assertEquals("refreshed 0", holder.state.value.message)
    }

    @Test
    fun loadOlderSocialRequiresAnEnabledSocialSource() = runTest {
        val harness = FeedHarness()
        harness.socialRepository.sources.value = emptyList()
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(FeedContract.Event.LoadOlderSocial)
        runCurrent()

        assertTrue(harness.socialRepository.refreshCalls.isEmpty())
    }

    @Test
    fun loadOlderSocialRefreshesOlderCursorAndRequestsPaging() = runTest {
        val harness = FeedHarness()
        harness.socialRepository.sources.value = listOf(testSocialSource("social-1"))
        harness.socialRepository.refreshReport = SocialRefreshReport(
            refreshedSourceIds = setOf("social-1"),
        )
        val holder = harness.create(backgroundScope)
        val effects = mutableListOf<FeedContract.Effect>()
        backgroundScope.launch { holder.effects.collect { effects += it } }
        runCurrent()

        holder.onEvent(FeedContract.Event.LoadOlderSocial)
        runCurrent()

        assertEquals(
            listOf<Pair<Set<String>?, CursorDirection>>(setOf("social-1") to CursorDirection.OLDER),
            harness.socialRepository.refreshCalls,
        )
        assertEquals("older loaded", holder.state.value.message)
        assertFalse(holder.state.value.isRefreshing)
        assertEquals(1, effects.size)
        assertEquals(FeedContract.Effect.RefreshPaging, effects.single())
    }

    @Test
    fun interactionSuccessShowsTheMessageAndRefreshesPaging() = runTest {
        val harness = FeedHarness()
        val holder = harness.create(backgroundScope)
        val effects = mutableListOf<FeedContract.Effect>()
        backgroundScope.launch { holder.effects.collect { effects += it } }
        runCurrent()

        holder.onEvent(FeedContract.Event.InteractSocial(testSocialPost(), SocialInteraction.LIKE, true))
        runCurrent()

        assertEquals("post updated", holder.state.value.message)
        assertEquals(
            listOf(Triple(testSocialPost(), SocialInteraction.LIKE, true)),
            harness.socialRepository.interactions,
        )
        assertEquals(1, effects.size)
        assertEquals(FeedContract.Effect.RefreshPaging, effects.single())
    }

    @Test
    fun interactionFailureShowsTheFailureMessageWithoutPagingRefresh() = runTest {
        val harness = FeedHarness()
        harness.socialRepository.interactHandler = { _, _, _ ->
            Result.failure(IllegalStateException("rate limited"))
        }
        val holder = harness.create(backgroundScope)
        val effects = mutableListOf<FeedContract.Effect>()
        backgroundScope.launch { holder.effects.collect { effects += it } }
        runCurrent()

        holder.onEvent(FeedContract.Event.InteractSocial(testSocialPost(), SocialInteraction.LIKE, true))
        runCurrent()

        assertEquals("rate limited", holder.state.value.message)
        assertTrue(effects.isEmpty())
    }

    @Test
    fun listPositionIsStoredAndPersisted() = runTest {
        val harness = FeedHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(
            FeedContract.Event.ListPositionChanged("alpha,beta:reader=true:social=:social-1", 5, 1),
        )
        runCurrent()

        val anchor = ListAnchor("alpha,beta:reader=true:social=:social-1", 5, 1)
        assertEquals(anchor, holder.state.value.listAnchor)
        assertEquals(anchor, harness.workspace.session.value.feed.listAnchor)
    }

    @Test
    fun refreshDiagnosticsExposeOnlyFailedFeedTasks() = runTest {
        val harness = FeedHarness()
        harness.coordinator.states.value = mapOf(
            "forum:a" to testRefreshTask("forum:a", RefreshStatus.FAILED, 5),
            "reader:b" to testRefreshTask("reader:b", RefreshStatus.FAILED, 9),
            "social:c" to testRefreshTask("social:c", RefreshStatus.FAILED, 12),
            "forum:ok" to testRefreshTask("forum:ok", RefreshStatus.SUCCEEDED, 20),
        )

        val holder = harness.create(backgroundScope)
        runCurrent()

        assertEquals(listOf("reader:b", "forum:a"), holder.state.value.refreshFailures.map { it.key })
    }

    @Test
    fun messageShownClearsTheSnackbarText() = runTest {
        val harness = FeedHarness()
        val holder = harness.create(backgroundScope)
        runCurrent()

        holder.onEvent(FeedContract.Event.InteractSocial(testSocialPost(), SocialInteraction.LIKE, true))
        runCurrent()
        holder.onEvent(FeedContract.Event.MessageShown)

        assertNull(holder.state.value.message)
    }
}
