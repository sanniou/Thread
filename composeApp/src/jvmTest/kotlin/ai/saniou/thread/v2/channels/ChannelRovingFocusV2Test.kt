package ai.saniou.thread.v2.channels

import ai.saniou.thread.v2.feed.FeedItemV2
import kotlin.test.Test
import kotlin.test.assertEquals

/** J/K walks the topic stream; Enter opens the focused topic's reading route. */
class ChannelRovingFocusV2Test {

    private fun topic(id: String, topicId: String = "t-$id") = ChannelTopicV2(
        topicId = topicId,
        feed = FeedItemV2(
            id = id,
            sourceId = "nmb",
            sourceName = "A岛",
            channelName = "综合版",
            title = id,
            excerpt = "",
            timeLabel = "now",
        ),
    )

    private val loaded = ChannelStateV2(
        selectedSourceId = "nmb",
        selectedChannelId = "1",
        topics = listOf(topic("a"), topic("b"), topic("c")),
        topicsPhase = ChannelTopicsPhaseV2.Ready,
    )

    private fun reduce(state: ChannelStateV2, event: ChannelEventV2): ChannelStateV2 =
        ChannelReducerV2.reduce(state, event).state

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(loaded, ChannelEventV2.FocusTopicNext)
        assertEquals("a", state.focusedTopicId)
        state = reduce(state, ChannelEventV2.FocusTopicNext)
        assertEquals("b", state.focusedTopicId)
        state = reduce(state, ChannelEventV2.FocusTopicPrevious)
        assertEquals("a", state.focusedTopicId)
    }

    @Test
    fun edgesSelectLoadedRows() {
        assertEquals("a", reduce(loaded, ChannelEventV2.FocusTopicFirst).focusedTopicId)
        assertEquals("c", reduce(loaded, ChannelEventV2.FocusTopicLast).focusedTopicId)
    }

    @Test
    fun enterOpensTheFocusedTopicRoute() {
        val reduction = ChannelReducerV2.reduce(
            loaded.copy(focusedTopicId = "b"),
            ChannelEventV2.OpenFocusedTopic,
        )
        // The page owner maps this effect to the reading route; no route is invented
        // in the reducer.
        val effect = reduction.effects.single() as ChannelEffectV2.OpenThread
        assertEquals("t-b", effect.topic.topicId)
        assertEquals("b", reduction.state.focusedTopicId)
    }
}
