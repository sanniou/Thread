package ai.saniou.forum.workflow.home

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.initializer.AppInitializer
import ai.saniou.forum.workflow.FakeChannelActionRepository
import ai.saniou.forum.workflow.FakeFavoriteRepository
import ai.saniou.forum.workflow.FakeNoticeRepository
import ai.saniou.forum.workflow.FakeRefreshCoordinator
import ai.saniou.forum.workflow.FakeSettingsRepository
import ai.saniou.forum.workflow.FakeViewModelSourceRepository
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.topicdetail.FakeChannelRepository
import ai.saniou.forum.workflow.topicdetail.FakeWorkspaceSessionRepository
import ai.saniou.forum.workflow.topicdetail.FakeImageUrlResolver
import ai.saniou.thread.domain.usecase.channel.FetchChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetFavoriteChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetLastOpenedChannelUseCase
import ai.saniou.thread.domain.usecase.channel.GetRecentChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.SaveLastOpenedChannelUseCase
import ai.saniou.thread.domain.usecase.channel.SignFavoriteChannelsUseCase
import ai.saniou.thread.domain.usecase.notice.GetNoticeUseCase
import ai.saniou.thread.domain.usecase.notice.MarkNoticeAsReadUseCase
import ai.saniou.thread.domain.usecase.post.ToggleFavoriteUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter tests for [ChannelViewModel]. The 16-argument production constructor is wired from
 * the same fakes the concern-holder tests use; assertions target construction and delegation,
 * not reducer transitions already covered by [ChannelReducerTest].
 */
class ChannelViewModelTest {

    @Test
    fun startsLoadingAndExposesTheRestoredSource() = runForumViewModelTest {
        val harness = ChannelViewModelHarness()

        val viewModel = harness.createViewModel()
        assertTrue(viewModel.state.value.categoriesState is UiStateWrapper.Loading)

        runCurrent()

        assertEquals(listOf("tieba"), viewModel.state.value.availableSources.map { it.id })
        assertEquals("tieba", viewModel.state.value.currentSourceId)
        assertNull(viewModel.state.value.currentChannel)
        assertEquals(emptySet(), viewModel.state.value.favoriteChannelIds)
    }

    @Test
    fun categoryAndHomeEventsAreForwardedToTheHolder() = runForumViewModelTest {
        val viewModel = ChannelViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(ChannelContract.Event.ToggleCategory("g1"))
        assertEquals("g1", viewModel.state.value.expandedGroupId)

        viewModel.onEvent(ChannelContract.Event.SelectChannel(testChannel("c1")))
        assertEquals("c1", viewModel.state.value.currentChannel?.id)

        viewModel.onEvent(ChannelContract.Event.SelectHome)
        assertNull(viewModel.state.value.currentChannel)
    }

    @Test
    fun favoriteToggleUsesTheInjectedUseCase() = runForumViewModelTest {
        val harness = ChannelViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(ChannelContract.Event.ToggleFavorite(testChannel("c1")))
        runCurrent()

        assertEquals(1, harness.favorites.toggles.size)
        assertEquals("c1", harness.favorites.toggles.single().second.id)
    }

    @Test
    fun noticeReadIsForwardedToTheNoticeUseCase() = runForumViewModelTest {
        val harness = ChannelViewModelHarness()
        harness.notices.latest.value = testNotice("notice-7")
        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals("notice-7", viewModel.state.value.notice?.id)

        viewModel.onEvent(ChannelContract.Event.MarkNoticeRead)
        runCurrent()

        assertTrue(harness.notices.fetches >= 1)
        assertEquals(listOf("notice-7"), harness.notices.markedRead)
    }
}

private class ChannelViewModelHarness(
    val channels: FakeChannelRepository = FakeChannelRepository(),
    val favorites: FakeFavoriteRepository = FakeFavoriteRepository(),
    val notices: FakeNoticeRepository = FakeNoticeRepository(),
    val actions: FakeChannelActionRepository = FakeChannelActionRepository(),
    val settings: FakeSettingsRepository = FakeSettingsRepository(),
    val workspace: FakeWorkspaceSessionRepository = FakeWorkspaceSessionRepository(),
    val coordinator: FakeRefreshCoordinator = FakeRefreshCoordinator(),
) {
    fun createViewModel(): ChannelViewModel = ChannelViewModel(
        getChannelsUseCase = GetChannelsUseCase(channels),
        getFavoriteChannelsUseCase = GetFavoriteChannelsUseCase(favorites),
        toggleFavoriteUseCase = ToggleFavoriteUseCase(favorites),
        appInitializer = AppInitializer(FakeImageUrlResolver()),
        getNoticeUseCase = GetNoticeUseCase(notices),
        markNoticeAsReadUseCase = MarkNoticeAsReadUseCase(notices),
        settingsRepository = settings,
        getAvailableSourcesUseCase = GetAvailableSourcesUseCase(FakeViewModelSourceRepository()),
        fetchChannelsUseCase = FetchChannelsUseCase(channels),
        getLastOpenedChannelUseCase = GetLastOpenedChannelUseCase(channels),
        getRecentChannelsUseCase = GetRecentChannelsUseCase(channels),
        saveLastOpenedChannelUseCase = SaveLastOpenedChannelUseCase(channels),
        observeRefreshDiagnosticsUseCase = ObserveRefreshDiagnosticsUseCase(coordinator),
        observeWorkspaceSessionUseCase = ObserveWorkspaceSessionUseCase(workspace),
        updateWorkspaceSessionUseCase = UpdateWorkspaceSessionUseCase(workspace),
        signFavoriteChannelsUseCase = SignFavoriteChannelsUseCase(actions),
    )
}
