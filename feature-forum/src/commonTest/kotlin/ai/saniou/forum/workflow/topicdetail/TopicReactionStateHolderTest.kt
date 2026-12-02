package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.usecase.post.DownvoteTopicUseCase
import ai.saniou.thread.domain.usecase.post.UpvoteTopicUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TopicReactionStateHolderTest {

    @Test
    fun upvoteSuccessEmitsMessageAndRefreshesTopic() = runTest {
        val reactions = FakeReactionRepository()
        val store = seededStore()
        val effects = collectEffects(store)
        var refreshes = 0
        val holder = createHolder(reactions, store, onTopicChanged = { refreshes++ })
        runCurrent()

        holder.onEvent(Event.UpvoteTopic)
        runCurrent()

        assertEquals(listOf(TEST_SOURCE_ID to TEST_TOPIC_ID), reactions.upvoteCalls)
        assertTrue(reactions.downvoteCalls.isEmpty())
        assertEquals(1, refreshes)
        assertFalse(store.state.value.isReacting)
        assertEquals(
            listOf(TopicDetailEffect.ShowMessage(TopicDetailMessage.UpvoteSucceeded)),
            effects,
        )
    }

    @Test
    fun downvoteSuccessEmitsMessageAndRefreshesTopic() = runTest {
        val reactions = FakeReactionRepository()
        val store = seededStore()
        val effects = collectEffects(store)
        var refreshes = 0
        val holder = createHolder(reactions, store, onTopicChanged = { refreshes++ })
        runCurrent()

        holder.onEvent(Event.DownvoteTopic)
        runCurrent()

        assertEquals(listOf(TEST_SOURCE_ID to TEST_TOPIC_ID), reactions.downvoteCalls)
        assertTrue(reactions.upvoteCalls.isEmpty())
        assertEquals(1, refreshes)
        assertEquals(
            listOf(TopicDetailEffect.ShowMessage(TopicDetailMessage.DownvoteSucceeded)),
            effects,
        )
    }

    @Test
    fun upvoteFailureReportsMessageWithoutRefresh() = runTest {
        val reactions = FakeReactionRepository().apply {
            upvoteResult = Result.failure(IllegalStateException("boom"))
        }
        val store = seededStore()
        val effects = collectEffects(store)
        var refreshes = 0
        val holder = createHolder(reactions, store, onTopicChanged = { refreshes++ })
        runCurrent()

        holder.onEvent(Event.UpvoteTopic)
        runCurrent()

        assertEquals(0, refreshes)
        assertFalse(store.state.value.isReacting)
        assertEquals(
            listOf(TopicDetailEffect.ShowMessage(TopicDetailMessage.UpvoteFailed("boom"))),
            effects,
        )
    }

    @Test
    fun downvoteFailureReportsMessageWithoutRefresh() = runTest {
        val reactions = FakeReactionRepository().apply {
            downvoteResult = Result.failure(IllegalStateException("nope"))
        }
        val store = seededStore()
        val effects = collectEffects(store)
        val holder = createHolder(reactions, store, onTopicChanged = {})
        runCurrent()

        holder.onEvent(Event.DownvoteTopic)
        runCurrent()

        assertEquals(
            listOf(TopicDetailEffect.ShowMessage(TopicDetailMessage.DownvoteFailed("nope"))),
            effects,
        )
    }

    @Test
    fun reactionIsGatedWhileInFlight() = runTest {
        val response = CompletableDeferred<Result<Unit>>()
        val reactions = FakeReactionRepository().apply {
            upvoteHandler = { _, _ -> response.await() }
        }
        val store = seededStore()
        var refreshes = 0
        val holder = createHolder(
            reactions,
            store,
            onTopicChanged = { refreshes++ },
        )
        runCurrent()

        holder.onEvent(Event.UpvoteTopic)
        runCurrent()
        assertTrue(store.state.value.isReacting)

        holder.onEvent(Event.DownvoteTopic)
        runCurrent()

        assertEquals(1, reactions.upvoteCalls.size)
        assertTrue(reactions.downvoteCalls.isEmpty())
        assertEquals(0, refreshes)

        response.complete(Result.success(Unit))
        runCurrent()

        assertEquals(1, refreshes)
        assertFalse(store.state.value.isReacting)
    }

    private fun seededStore(): TopicDetailStore = TopicDetailStore(
        TopicDetailUiState(topicWrapper = UiStateWrapper.Success(testTopicMetadata())),
    )

    private fun TestScope.createHolder(
        reactions: FakeReactionRepository,
        store: TopicDetailStore,
        onTopicChanged: () -> Unit,
    ): TopicReactionStateHolder {
        val dependencies = TopicReactionDependencies(
            sourceId = TEST_SOURCE_ID,
            topicId = TEST_TOPIC_ID,
            upvoteTopic = UpvoteTopicUseCase(reactions),
            downvoteTopic = DownvoteTopicUseCase(reactions),
            onTopicChanged = onTopicChanged,
        )
        return TopicReactionStateHolder(dependencies, store, backgroundScope)
    }
}