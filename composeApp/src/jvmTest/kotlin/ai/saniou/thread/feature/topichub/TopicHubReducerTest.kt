package ai.saniou.thread.feature.topichub

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopicHubReducerTest {

    private fun state() = TopicHubState(
        sourceId = "tieba",
        topicId = "hub-1",
        topicName = "摄影",
    )

    @Test
    fun loadReturnsTheReadEffectAndKeepsCurrentPayload() {
        val loaded = state().copy(
            phase = TopicHubPhase.Ready,
            hub = testTopicHub,
        )

        val reduction = TopicHubReducer.reduce(loaded, TopicHubEvent.Retry)

        assertEquals(TopicHubPhase.Loading, reduction.state.phase)
        assertEquals(testTopicHub, reduction.state.hub)
        assertNull(reduction.state.error)
        assertEquals(
            listOf(TopicHubEffect.Load("tieba", "hub-1", "摄影")),
            reduction.effects,
        )
    }

    @Test
    fun loadedPublishesTheHubAndClearsErrors() {
        val failed = state().copy(phase = TopicHubPhase.Error, error = "offline")

        val reduction = TopicHubReducer.reduce(
            failed,
            TopicHubEvent.Loaded(testTopicHub),
        )

        assertEquals(TopicHubPhase.Ready, reduction.state.phase)
        assertEquals(testTopicHub, reduction.state.hub)
        assertNull(reduction.state.error)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aNullHubIsAnHonestEmptyState() {
        val reduction = TopicHubReducer.reduce(
            state(),
            TopicHubEvent.Loaded(null),
        )

        assertEquals(TopicHubPhase.Ready, reduction.state.phase)
        assertNull(reduction.state.hub)
        assertTrue(reduction.state.isEmpty)
    }

    @Test
    fun failureKeepsAReadyPayloadButShowsTheError() {
        val loaded = state().copy(phase = TopicHubPhase.Ready, hub = testTopicHub)

        val reduction = TopicHubReducer.reduce(
            loaded,
            TopicHubEvent.Failed("刷新失败"),
        )

        assertEquals(TopicHubPhase.Ready, reduction.state.phase)
        assertEquals(testTopicHub, reduction.state.hub)
        assertEquals("刷新失败", reduction.state.error)
    }

    @Test
    fun failureWithoutPayloadBecomesTheErrorPhase() {
        val reduction = TopicHubReducer.reduce(
            state(),
            TopicHubEvent.Failed("话题接口超时"),
        )

        assertEquals(TopicHubPhase.Error, reduction.state.phase)
        assertEquals("话题接口超时", reduction.state.error)
    }

    @Test
    fun unsupportedClearsThePayload() {
        val loaded = state().copy(phase = TopicHubPhase.Ready, hub = testTopicHub)

        val reduction = TopicHubReducer.reduce(
            loaded,
            TopicHubEvent.Unsupported,
        )

        assertEquals(TopicHubPhase.Unsupported, reduction.state.phase)
        assertNull(reduction.state.hub)
    }

    @Test
    fun openingAKnownThreadAndForumProducesNavigationEffects() {
        val loaded = state().copy(phase = TopicHubPhase.Ready, hub = testTopicHub)

        val thread = TopicHubReducer.reduce(
            loaded,
            TopicHubEvent.OpenThread("t1"),
        )
        assertEquals(
            listOf(TopicHubEffect.OpenThread("tieba", "t1")),
            thread.effects,
        )

        val forum = TopicHubReducer.reduce(
            loaded,
            TopicHubEvent.OpenForum("42"),
        )
        assertEquals(
            listOf(TopicHubEffect.OpenForum("tieba", "42")),
            forum.effects,
        )
    }

    @Test
    fun unknownThreadAndForumAreNoOps() {
        val loaded = state().copy(phase = TopicHubPhase.Ready, hub = testTopicHub)

        assertTrue(
            TopicHubReducer.reduce(loaded, TopicHubEvent.OpenThread("missing")).effects.isEmpty(),
        )
        assertTrue(
            TopicHubReducer.reduce(loaded, TopicHubEvent.OpenForum("missing")).effects.isEmpty(),
        )
    }
}
