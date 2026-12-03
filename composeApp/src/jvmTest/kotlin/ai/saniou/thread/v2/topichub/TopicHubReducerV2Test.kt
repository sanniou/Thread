package ai.saniou.thread.v2.topichub

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopicHubReducerV2Test {

    private fun state() = TopicHubStateV2(
        sourceId = "tieba",
        topicId = "hub-1",
        topicName = "摄影",
    )

    @Test
    fun loadReturnsTheReadEffectAndKeepsCurrentPayload() {
        val loaded = state().copy(
            phase = TopicHubPhaseV2.Ready,
            hub = testTopicHub,
        )

        val reduction = TopicHubReducerV2.reduce(loaded, TopicHubEventV2.Retry)

        assertEquals(TopicHubPhaseV2.Loading, reduction.state.phase)
        assertEquals(testTopicHub, reduction.state.hub)
        assertNull(reduction.state.error)
        assertEquals(
            listOf(TopicHubEffectV2.Load("tieba", "hub-1", "摄影")),
            reduction.effects,
        )
    }

    @Test
    fun loadedPublishesTheHubAndClearsErrors() {
        val failed = state().copy(phase = TopicHubPhaseV2.Error, error = "offline")

        val reduction = TopicHubReducerV2.reduce(
            failed,
            TopicHubEventV2.Loaded(testTopicHub),
        )

        assertEquals(TopicHubPhaseV2.Ready, reduction.state.phase)
        assertEquals(testTopicHub, reduction.state.hub)
        assertNull(reduction.state.error)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aNullHubIsAnHonestEmptyState() {
        val reduction = TopicHubReducerV2.reduce(
            state(),
            TopicHubEventV2.Loaded(null),
        )

        assertEquals(TopicHubPhaseV2.Ready, reduction.state.phase)
        assertNull(reduction.state.hub)
        assertTrue(reduction.state.isEmpty)
    }

    @Test
    fun failureKeepsAReadyPayloadButShowsTheError() {
        val loaded = state().copy(phase = TopicHubPhaseV2.Ready, hub = testTopicHub)

        val reduction = TopicHubReducerV2.reduce(
            loaded,
            TopicHubEventV2.Failed("刷新失败"),
        )

        assertEquals(TopicHubPhaseV2.Ready, reduction.state.phase)
        assertEquals(testTopicHub, reduction.state.hub)
        assertEquals("刷新失败", reduction.state.error)
    }

    @Test
    fun failureWithoutPayloadBecomesTheErrorPhase() {
        val reduction = TopicHubReducerV2.reduce(
            state(),
            TopicHubEventV2.Failed("话题接口超时"),
        )

        assertEquals(TopicHubPhaseV2.Error, reduction.state.phase)
        assertEquals("话题接口超时", reduction.state.error)
    }

    @Test
    fun unsupportedClearsThePayload() {
        val loaded = state().copy(phase = TopicHubPhaseV2.Ready, hub = testTopicHub)

        val reduction = TopicHubReducerV2.reduce(
            loaded,
            TopicHubEventV2.Unsupported,
        )

        assertEquals(TopicHubPhaseV2.Unsupported, reduction.state.phase)
        assertNull(reduction.state.hub)
    }

    @Test
    fun openingAKnownThreadAndForumProducesNavigationEffects() {
        val loaded = state().copy(phase = TopicHubPhaseV2.Ready, hub = testTopicHub)

        val thread = TopicHubReducerV2.reduce(
            loaded,
            TopicHubEventV2.OpenThread("t1"),
        )
        assertEquals(
            listOf(TopicHubEffectV2.OpenThread("tieba", "t1")),
            thread.effects,
        )

        val forum = TopicHubReducerV2.reduce(
            loaded,
            TopicHubEventV2.OpenForum("42"),
        )
        assertEquals(
            listOf(TopicHubEffectV2.OpenForum("tieba", "42")),
            forum.effects,
        )
    }

    @Test
    fun unknownThreadAndForumAreNoOps() {
        val loaded = state().copy(phase = TopicHubPhaseV2.Ready, hub = testTopicHub)

        assertTrue(
            TopicHubReducerV2.reduce(loaded, TopicHubEventV2.OpenThread("missing")).effects.isEmpty(),
        )
        assertTrue(
            TopicHubReducerV2.reduce(loaded, TopicHubEventV2.OpenForum("missing")).effects.isEmpty(),
        )
    }
}
