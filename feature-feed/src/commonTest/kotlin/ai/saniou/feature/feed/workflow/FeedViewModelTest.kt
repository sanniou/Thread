package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.usecase.feed.GetTimelineUseCase
import ai.saniou.thread.domain.usecase.feed.RefreshTimelineUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.LoadOlderSocialTimelineUseCase
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Adapter tests for [FeedViewModel]: the production constructor wires every use case into the
 * feed holder, the adapter exposes the holder state and forwards source/timeline events.
 *
 * All tests run through [runFeedViewModelTest], which owns the `Dispatchers.Main` fixture and
 * cancels model coroutines before Main is reset; see `FeedViewModelTestSupport.kt`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTest {

    @Test
    fun exposesTheHolderInitialStateAndSources() = runFeedViewModelTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(testFeedSource("forum-1"))
        harness.socialRepository.sources.value = listOf(testSocialSource("social-1"))

        val viewModel = harness.createViewModel()
        runCurrent()

        val state = viewModel.state.value
        assertEquals(listOf("forum-1"), state.sources.map { it.id })
        assertEquals(listOf("social-1"), state.socialSources.map { it.id })
        assertTrue(state.includeReader)
        assertTrue(state.includeSocial)
        assertFalse(state.isRefreshing)
    }

    @Test
    fun sourceTogglesAreForwardedToTheHolder() = runFeedViewModelTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(testFeedSource("forum-1"))

        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(FeedContract.Event.ToggleReader)
        assertFalse(viewModel.state.value.includeReader)

        // A toggle round-trip proves the event is delegated to the holder reducer.
        val before = viewModel.state.value.selectedSourceIds
        viewModel.onEvent(FeedContract.Event.ToggleSource("forum-1"))
        val after = viewModel.state.value.selectedSourceIds
        assertTrue(before != after)
        viewModel.onEvent(FeedContract.Event.ToggleSource("forum-1"))
        assertEquals(before, viewModel.state.value.selectedSourceIds)

        viewModel.onEvent(FeedContract.Event.ToggleSocial)
        assertFalse(viewModel.state.value.includeSocial)
    }

    @Test
    fun listAnchorEventsReachTheHolderWithoutAdapterMapping() = runFeedViewModelTest {
        val viewModel = FeedHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(FeedContract.Event.ListPositionChanged("feed", index = 3, offset = 12))

        val anchor = assertNotNull(viewModel.state.value.listAnchor)
        assertEquals("feed", anchor.contextKey)
        assertEquals(3, anchor.index)
        assertEquals(12, anchor.offset)
    }

    @Test
    fun timelineFlowIsExposedFromTheHolder() = runFeedViewModelTest {
        val harness = FeedHarness()
        harness.sourceRepository.sources.value = listOf(testFeedSource("forum-1"))

        val viewModel = harness.createViewModel()
        runCurrent()

        // Collecting the exposed flow must reach the production use case unchanged.
        backgroundScope.launch { viewModel.state.value.timeline.collect { } }
        runCurrent()
        assertTrue(harness.feedRepository.timelineCalls.isNotEmpty())
    }
}

private fun FeedHarness.createViewModel(): FeedViewModel = FeedViewModel(
    getTimeline = GetTimelineUseCase(feedRepository),
    refreshTimeline = RefreshTimelineUseCase(feedRepository),
    getAvailableSources = GetAvailableSourcesUseCase(sourceRepository),
    observeSocialSources = ObserveSocialSourcesUseCase(socialRepository),
    interactWithSocialPost = InteractWithSocialPostUseCase(socialRepository),
    loadOlderSocialTimeline = LoadOlderSocialTimelineUseCase(socialRepository),
    observeRefreshDiagnostics = ObserveRefreshDiagnosticsUseCase(coordinator),
    observeWorkspaceSession = ObserveWorkspaceSessionUseCase(workspace),
    updateWorkspaceSession = UpdateWorkspaceSessionUseCase(workspace),
)
