package ai.saniou.forum.workflow.topicdetail

import ai.saniou.forum.workflow.FakeViewModelSourceRepository
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.viewModelSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.bookmark.AddBookmarkUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.post.DownvoteTopicUseCase
import ai.saniou.thread.domain.usecase.post.PrepareReportUseCase
import ai.saniou.thread.domain.usecase.post.UpvoteTopicUseCase
import ai.saniou.thread.domain.usecase.subscription.GetActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.IsSubscribedUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import ai.saniou.thread.domain.usecase.thread.FetchTopicImagePageUseCase
import ai.saniou.thread.domain.usecase.thread.GetSubCommentsUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicCommentsPagerUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicImagesUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicMetadataUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastAccessTimeUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastReadCommentIdUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for the 21-argument [TopicDetailViewModel]. The adapter builds five concern
 * holders from the injected use cases/ports; assertions cover the capability seam, the shared
 * state exposure and facade event routing.
 */
class TopicDetailViewModelTest {

    @Test
    fun initialStateAndReportCapabilityComeFromTheAdapter() = runForumViewModelTest {
        val viewModel = TopicDetailViewModelHarness().createViewModel()

        assertEquals(false, viewModel.state.value.supportsReport)
        assertFalse(viewModel.state.value.showReportDialog)
        assertFalse(viewModel.state.value.isPoOnlyMode)
        assertFalse(viewModel.state.value.isReverseOrder)
    }

    @Test
    fun supportedSourceOpensTheReportDialogThroughTheFacade() = runForumViewModelTest {
        val harness = TopicDetailViewModelHarness(supportsReport = true)
        val viewModel = harness.createViewModel()
        runCurrent()

        assertTrue(viewModel.state.value.supportsReport)

        viewModel.onEvent(TopicDetailContract.Event.ReportPost("post-1"))
        assertTrue(viewModel.state.value.showReportDialog)
        assertEquals("post-1", viewModel.state.value.reportTargetPostId)

        viewModel.onEvent(TopicDetailContract.Event.DismissReport)
        assertFalse(viewModel.state.value.showReportDialog)
    }

    @Test
    fun metadataAndPagerAreWiredFromTheConstructorArguments() = runForumViewModelTest {
        val harness = TopicDetailViewModelHarness()
        val viewModel = harness.createViewModel()
        followReplies(viewModel)
        runCurrent()

        assertEquals("测试吧", viewModel.state.value.forumName)
        assertEquals(listOf(MetadataCall("tieba", TEST_TOPIC_ID, false)), harness.topics.metadataCalls)
        assertTrue(harness.topics.pagerCalls.isNotEmpty())
    }

    @Test
    fun poOnlyAndReverseTogglesReachTheRepliesHolder() = runForumViewModelTest {
        val harness = TopicDetailViewModelHarness()
        val viewModel = harness.createViewModel()
        followReplies(viewModel)
        runCurrent()

        viewModel.onEvent(TopicDetailContract.Event.TogglePoOnlyMode)
        runCurrent()

        assertEquals(true, harness.topics.pagerCalls.last().isPoOnly)
        assertTrue(viewModel.state.value.isPoOnlyMode)

        viewModel.onEvent(TopicDetailContract.Event.ToggleReverseOrder)
        runCurrent()

        assertEquals(true, harness.topics.pagerCalls.last().isReverse)
        assertTrue(viewModel.state.value.isReverseOrder)
    }
}

/**
 * Collects whichever reply pager is current so fake pager requests are recorded, mirroring
 * what `collectAsLazyPagingItems` does in the screen.
 */
private fun kotlinx.coroutines.test.TestScope.followReplies(viewModel: TopicDetailViewModel) {
    backgroundScope.launch {
        viewModel.state
            .map { it.replies }
            .distinctUntilChanged()
            .collectLatest { pager -> pager.collect { } }
    }
}

private class TopicDetailViewModelHarness(
    supportsReport: Boolean = false,
) {
    val topics = FakeTopicRepository()
    val subscriptions = FakeSubscriptionRepository()
    val bookmarks = FakeBookmarkRepository()
    val channels = FakeChannelRepository()
    val history = FakeHistoryRepository()
    val reactions = FakeReactionRepository()
    val reports = FakeReportRepository()
    val blocks = FakeContentBlockRepository()
    val graph = FakeContentGraphRepository()
    val workspace = FakeWorkspaceSessionRepository()
    private val sources = FakeViewModelSourceRepository(
        listOf(viewModelSource(capabilities = SourceCapabilities(supportsReport = supportsReport))),
    )

    fun createViewModel(): TopicDetailViewModel = TopicDetailViewModel(
        params = TopicDetailViewModelParams(sourceId = "tieba", topicId = TEST_TOPIC_ID),
        getTopicMetadataUseCase = GetTopicMetadataUseCase(topics),
        getTopicCommentsPagerUseCase = GetTopicCommentsPagerUseCase(topics),
        getSubCommentsUseCase = GetSubCommentsUseCase(topics),
        toggleSubscriptionUseCase = ToggleSubscriptionUseCase(subscriptions),
        addBookmarkUseCase = AddBookmarkUseCase(bookmarks),
        getActiveSubscriptionKeyUseCase = GetActiveSubscriptionKeyUseCase(subscriptions),
        isSubscribedUseCase = IsSubscribedUseCase(subscriptions),
        getChannelNameUseCase = GetChannelNameUseCase(channels),
        updateTopicLastAccessTimeUseCase = UpdateTopicLastAccessTimeUseCase(topics, history),
        updateTopicLastReadCommentIdUseCase = UpdateTopicLastReadCommentIdUseCase(topics),
        imageUrlResolver = FakeImageUrlResolver(),
        upvoteTopicUseCase = UpvoteTopicUseCase(reactions),
        downvoteTopicUseCase = DownvoteTopicUseCase(reactions),
        prepareReportUseCase = PrepareReportUseCase(reports),
        sourceRepository = sources,
        observeContentBlocks = ObserveContentBlocksUseCase(blocks),
        contentGraphRepository = graph,
        updateWorkspaceSessionUseCase = UpdateWorkspaceSessionUseCase(workspace),
        getTopicImagesUseCase = GetTopicImagesUseCase(topics),
        fetchTopicImagePageUseCase = FetchTopicImagePageUseCase(topics),
    )
}
