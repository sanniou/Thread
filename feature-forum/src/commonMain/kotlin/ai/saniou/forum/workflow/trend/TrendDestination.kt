package ai.saniou.forum.workflow.trend

import ai.saniou.thread.domain.model.TrendItem

/** Where a trend card leads: a thread, or a topic aggregation hub. */
sealed interface TrendDestination {
    data class Thread(val topicId: String) : TrendDestination
    data class TopicHub(val topicId: String, val topicName: String) : TrendDestination
}

/**
 * Tieba「话题」items carry a topic id, not a thread id. Opening them as a thread
 * silently failed; route them to the topic hub instead.
 */
fun TrendItem.destination(): TrendDestination {
    val hubId = aggregateTopicId
    return if (!hubId.isNullOrBlank()) {
        TrendDestination.TopicHub(
            topicId = hubId,
            topicName = aggregateTopicName ?: title.orEmpty(),
        )
    } else {
        TrendDestination.Thread(topicId)
    }
}
