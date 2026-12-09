package ai.saniou.thread.feature.channels

import ai.saniou.thread.feature.feed.FeedItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** J/K walks the topic stream; Enter opens the focused topic's reading route. */
class ChannelRovingFocusTest {

    private fun topic(id: String, topicId: String = "t-$id") = ChannelTopic(
        topicId = topicId,
        feed = FeedItem(
            id = id,
            sourceId = "nmb",
            sourceName = "A岛",
            channelName = "综合版",
            title = id,
            excerpt = "",
            timeLabel = "now",
        ),
    )

    private val loaded = ChannelState(
        selectedSourceId = "nmb",
        selectedChannelId = "1",
        topics = listOf(topic("a"), topic("b"), topic("c")),
        topicsPhase = ChannelTopicsPhase.Ready,
    )

    private fun reduce(state: ChannelState, event: ChannelEvent): ChannelState =
        ChannelReducer.reduce(state, event).state

    @Test
    fun jkMovesAndClamps() {
        var state = reduce(loaded, ChannelEvent.FocusTopicNext)
        assertEquals("a", state.focusedTopicId)
        state = reduce(state, ChannelEvent.FocusTopicNext)
        assertEquals("b", state.focusedTopicId)
        state = reduce(state, ChannelEvent.FocusTopicPrevious)
        assertEquals("a", state.focusedTopicId)
    }

    @Test
    fun edgesSelectLoadedRows() {
        assertEquals("a", reduce(loaded, ChannelEvent.FocusTopicFirst).focusedTopicId)
        assertEquals("c", reduce(loaded, ChannelEvent.FocusTopicLast).focusedTopicId)
    }

    @Test
    fun enterOpensTheFocusedTopicRoute() {
        val reduction = ChannelReducer.reduce(
            loaded.copy(focusedTopicId = "b"),
            ChannelEvent.OpenFocusedTopic,
        )
        // The page owner maps this effect to the reading route; no route is invented
        // in the reducer.
        val effect = reduction.effects.single() as ChannelEffect.OpenThread
        assertEquals("t-b", effect.topic.topicId)
        assertEquals("b", reduction.state.focusedTopicId)
    }
}
