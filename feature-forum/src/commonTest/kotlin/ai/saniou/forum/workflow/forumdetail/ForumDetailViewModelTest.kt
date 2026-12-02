package ai.saniou.forum.workflow.forumdetail

import ai.saniou.forum.workflow.FakeChannelActionRepository
import ai.saniou.forum.workflow.FakeForumDetailRepository
import ai.saniou.forum.workflow.FakeViewModelSourceRepository
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.viewModelSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.usecase.channel.GetForumDetailUseCase
import ai.saniou.thread.domain.usecase.channel.GetForumRulesUseCase
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter tests for [ForumDetailViewModel]: capability detection happens in the adapter from
 * the injected source catalog, state comes from the holder, and events/effects are delegated.
 */
class ForumDetailViewModelTest {

    @Test
    fun routeArgumentsAndCapabilitiesAreWiredIntoTheHolder() = runForumViewModelTest {
        val harness = ForumDetailHarness(
            capabilities = SourceCapabilities(
                supportsForumDetail = true,
                supportsForumRules = true,
            ),
        )

        val viewModel = harness.createViewModel()
        assertEquals("c1", viewModel.state.value.channelId)
        assertEquals("Forum", viewModel.state.value.forumName)
        assertTrue(viewModel.state.value.isSupported)
        assertTrue(viewModel.state.value.supportsRules)
        assertTrue(viewModel.state.value.isLoading)

        runCurrent()

        assertEquals("Forum detail", viewModel.state.value.detail?.forumName)
        assertFalse(viewModel.state.value.isLoading)
        assertNull(viewModel.state.value.errorMessage)
    }

    @Test
    fun unsupportedSourceSkipsTheLoadAndKeepsTheCapabilityFlags() = runForumViewModelTest {
        val harness = ForumDetailHarness(capabilities = SourceCapabilities())

        val viewModel = harness.createViewModel()
        runCurrent()

        assertFalse(viewModel.state.value.isSupported)
        assertFalse(viewModel.state.value.supportsRules)
        assertTrue(harness.details.calls.isEmpty())
    }

    @Test
    fun rulesAndThreadEventsAreForwarded() = runForumViewModelTest {
        val harness = ForumDetailHarness(
            capabilities = SourceCapabilities(
                supportsForumDetail = true,
                supportsForumRules = true,
            ),
        )
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(ForumDetailContract.Event.LoadRules)
        runCurrent()

        assertTrue(viewModel.state.value.showRules)
        assertEquals(listOf("tieba" to "c1"), harness.actions.ruleCalls)

        viewModel.onEvent(ForumDetailContract.Event.HideRules)
        assertFalse(viewModel.state.value.showRules)
    }

    @Test
    fun openThreadEmitsTheNavigationEffect() = runForumViewModelTest {
        val viewModel = ForumDetailHarness().createViewModel()
        val effects = mutableListOf<ForumDetailContract.Effect>()
        backgroundScope.launch { viewModel.effect.collect { effects += it } }
        runCurrent()

        viewModel.onEvent(ForumDetailContract.Event.OpenThread("topic-9"))
        runCurrent()

        assertEquals(1, effects.size)
        assertEquals(ForumDetailContract.Effect.NavigateToThread("topic-9"), effects.single())
    }
}

private class ForumDetailHarness(
    capabilities: SourceCapabilities = SourceCapabilities(supportsForumDetail = true),
    val details: FakeForumDetailRepository = FakeForumDetailRepository(
        Result.success(
            ai.saniou.thread.domain.model.forum.ForumDetail(
                channelId = "c1",
                forumName = "Forum detail",
            ),
        ),
    ),
    val actions: FakeChannelActionRepository = FakeChannelActionRepository(),
) {
    private val sourceRepository = FakeViewModelSourceRepository(
        listOf(viewModelSource(capabilities = capabilities)),
    )

    fun createViewModel(): ForumDetailViewModel = ForumDetailViewModel(
        sourceId = "tieba",
        channelId = "c1",
        forumName = "Forum",
        getForumDetail = GetForumDetailUseCase(details),
        getForumRules = GetForumRulesUseCase(actions),
        sourceRepository = sourceRepository,
    )
}
