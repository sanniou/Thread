package ai.saniou.forum.workflow.topic

import ai.saniou.forum.workflow.FakeChannelActionRepository
import ai.saniou.forum.workflow.FakeViewModelSourceRepository
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.topicdetail.FakeChannelRepository
import ai.saniou.forum.workflow.topicdetail.FakeContentBlockRepository
import ai.saniou.forum.workflow.viewModelSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelDetailUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelTopicsPagingUseCase
import ai.saniou.thread.domain.usecase.channel.GetForumRulesUseCase
import ai.saniou.thread.domain.usecase.channel.SetChannelFallbackModeUseCase
import ai.saniou.thread.domain.usecase.channel.SignChannelUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Adapter tests for [TopicViewModel]: route arguments and source capabilities are wired into
 * the facade holder, whose state/effects it exposes unchanged (paging lives in the state).
 */
class TopicViewModelTest {

    @Test
    fun initialCapabilitiesAndRouteAreExposed() = runForumViewModelTest {
        val harness = TopicViewModelHarness(supportsForumRules = true)

        val viewModel = harness.createViewModel()

        assertEquals("", viewModel.state.value.channelName)
        assertEquals(1, viewModel.state.value.page)
        assertTrue(viewModel.state.value.capabilities.supportsForumRules)
        assertFalse(viewModel.state.value.showInfoDialog)

        runCurrent()
        assertEquals("测试吧", viewModel.state.value.channelName)
    }

    @Test
    fun pagingFlowIsPartOfTheExposedState() = runForumViewModelTest {
        val viewModel = TopicViewModelHarness().createViewModel()
        runCurrent()

        val collected = mutableListOf<PagingData<Topic>>()
        val statePaging = viewModel.state.value.topics
        backgroundScope.launch { statePaging.collect { collected += it } }
        runCurrent()

        assertTrue(collected.isNotEmpty())
        assertSame(statePaging, viewModel.state.value.topics)
    }

    @Test
    fun dialogEventsAreForwardedToTheMetadataHolder() = runForumViewModelTest {
        val viewModel = TopicViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(TopicContract.Event.ToggleInfoDialog(true))
        assertTrue(viewModel.state.value.showInfoDialog)

        viewModel.onEvent(TopicContract.Event.ToggleRulesDialog(true))
        assertTrue(viewModel.state.value.showRulesDialog)
    }

    @Test
    fun forumRulesLoadThroughTheInjectedUseCase() = runForumViewModelTest {
        val harness = TopicViewModelHarness(supportsForumRules = true)
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(TopicContract.Event.LoadForumRules)
        runCurrent()

        assertEquals(listOf("tieba" to "c1"), harness.actions.ruleCalls)
        assertNotNull(viewModel.state.value.forumRules)
    }

    @Test
    fun signingIsGatedByTheSourceCapability() = runForumViewModelTest {
        val supported = TopicViewModelHarness(supportsChannelSign = true)
        val supportedViewModel = supported.createViewModel()
        runCurrent()
        supportedViewModel.onEvent(TopicContract.Event.SignChannel)
        runCurrent()
        assertEquals(1, supported.actions.signCalls.size)

        val unsupported = TopicViewModelHarness(supportsChannelSign = false)
        unsupported.createViewModel().onEvent(TopicContract.Event.SignChannel)
        runCurrent()
        assertTrue(unsupported.actions.signCalls.isEmpty())
    }
}

private class TopicViewModelHarness(
    supportsChannelSign: Boolean = false,
    supportsForumRules: Boolean = false,
) {
    val channels = FakeChannelRepository()
    val actions = FakeChannelActionRepository()
    val blocks = FakeContentBlockRepository()
    private val sources = FakeViewModelSourceRepository(
        listOf(
            viewModelSource(
                capabilities = SourceCapabilities(
                    supportsChannelSign = supportsChannelSign,
                    supportsForumRules = supportsForumRules,
                ),
            ),
        ),
    )

    fun createViewModel(): TopicViewModel = TopicViewModel(
        getChannelTopicsPagingUseCase = GetChannelTopicsPagingUseCase(channels),
        setChannelFallbackModeUseCase = SetChannelFallbackModeUseCase(channels),
        getChannelDetailUseCase = GetChannelDetailUseCase(channels),
        getChannelNameUseCase = GetChannelNameUseCase(channels),
        sourceRepository = sources,
        signChannelUseCase = SignChannelUseCase(actions),
        getForumRulesUseCase = GetForumRulesUseCase(actions),
        observeContentBlocks = ObserveContentBlocksUseCase(blocks),
        sourceId = "tieba",
        channelId = "c1",
        channelCategoryId = "g1",
    )
}
