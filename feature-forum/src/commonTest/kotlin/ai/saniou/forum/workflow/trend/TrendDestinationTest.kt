package ai.saniou.forum.workflow.trend

import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendPayload
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TrendDestinationTest {

    private fun item(payload: Map<String, Any> = emptyMap()) = TrendItem(
        topicId = "topic-1",
        sourceId = "tieba",
        title = "标题",
        contentPreview = "预览",
        rank = null,
        hotness = null,
        channel = "吧",
        author = "作者",
        payload = payload,
    )

    @Test
    fun plainThreadItemOpensThread() {
        val destination = item().destination()

        assertIs<TrendDestination.Thread>(destination)
        assertEquals("topic-1", destination.topicId)
    }

    @Test
    fun aggregateTopicItemOpensHubWithTopicName() {
        val destination = item(
            mapOf(
                TrendPayload.TOPIC_HUB_ID to "500",
                TrendPayload.TOPIC_HUB_NAME to "Kotlin 话题",
            ),
        ).destination()

        assertIs<TrendDestination.TopicHub>(destination)
        assertEquals("500", destination.topicId)
        assertEquals("Kotlin 话题", destination.topicName)
    }

    @Test
    fun aggregateTopicWithoutNameFallsBackToTitleOrEmpty() {
        val withTitle = item(mapOf(TrendPayload.TOPIC_HUB_ID to "500")).destination()
        assertEquals("标题", assertIs<TrendDestination.TopicHub>(withTitle).topicName)

        val blankHubId = item(mapOf(TrendPayload.TOPIC_HUB_ID to " ")).destination()
        assertIs<TrendDestination.Thread>(blankHubId)
    }
}
