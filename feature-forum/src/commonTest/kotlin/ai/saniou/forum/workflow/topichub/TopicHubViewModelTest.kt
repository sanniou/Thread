package ai.saniou.forum.workflow.topichub

import ai.saniou.forum.workflow.FakeTopicHubRepository
import ai.saniou.forum.workflow.FakeViewModelSourceRepository
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.viewModelSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.usecase.thread.GetTopicHubUseCase
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Adapter tests for [TopicHubViewModel]: route identity, the capability gate and the navigation
 * effect channel are all wired by the adapter from its constructor arguments.
 */
class TopicHubViewModelTest {

    @Test
    fun routeIdentityIsExposedBeforeLoading() = runForumViewModelTest {
        val viewModel = TopicHubViewModelHarness(supportsTopicHub = true).createViewModel()

        assertEquals("topic-1", viewModel.state.value.topicId)
        assertEquals("Topic", viewModel.state.value.topicName)
        assertTrue(viewModel.state.value.isLoading)
    }

    @Test
    fun hubLoadsThroughTheInjectedUseCase() = runForumViewModelTest {
        val harness = TopicHubViewModelHarness(supportsTopicHub = true)
        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals(
            listOf(Triple("tieba", "topic-1", "Topic")),
            harness.hubs.calls,
        )
        assertEquals("Hub", viewModel.state.value.hub?.name)
    }

    @Test
    fun unsupportedSourceSkipsTheHubRequest() = runForumViewModelTest {
        val harness = TopicHubViewModelHarness(supportsTopicHub = false)
        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals(false, viewModel.state.value.isSupported)
        assertTrue(harness.hubs.calls.isEmpty())
    }

    @Test
    fun navigationEventsEmitTheContractEffects() = runForumViewModelTest {
        val viewModel = TopicHubViewModelHarness(supportsTopicHub = true).createViewModel()
        val effects = mutableListOf<TopicHubContract.Effect>()
        backgroundScope.launch { viewModel.effect.collect { effects += it } }
        runCurrent()

        viewModel.onEvent(TopicHubContract.Event.OpenThread("topic-9"))
        viewModel.onEvent(TopicHubContract.Event.OpenChannel(testChannel("c9")))
        runCurrent()

        assertEquals(2, effects.size)
        assertEquals(TopicHubContract.Effect.NavigateToThread("topic-9"), effects[0])
        assertEquals(TopicHubContract.Effect.NavigateToChannel(testChannel("c9")), effects[1])
    }
}

private fun testChannel(id: String) = ai.saniou.thread.domain.model.forum.Channel(
    id = id,
    name = "Channel $id",
    displayName = "Channel $id",
    description = "",
    descriptionText = null,
    groupId = "g1",
    groupName = "Group",
    sourceName = "Tieba",
    sort = null,
    topicCount = null,
    postCount = null,
    autoDelete = null,
    sourceId = "tieba",
)

private class TopicHubViewModelHarness(
    supportsTopicHub: Boolean = true,
    val hubs: FakeTopicHubRepository = FakeTopicHubRepository(
        Result.success(TopicHub(id = "hub-1", name = "Hub")),
    ),
) {
    private val sources = FakeViewModelSourceRepository(
        listOf(viewModelSource(capabilities = SourceCapabilities(supportsTopicHub = supportsTopicHub))),
    )

    fun createViewModel(): TopicHubViewModel = TopicHubViewModel(
        sourceId = "tieba",
        topicId = "topic-1",
        topicName = "Topic",
        getTopicHub = GetTopicHubUseCase(hubs),
        sourceRepository = sources,
    )
}
