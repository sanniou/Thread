package ai.saniou.thread.domain.model

// 趋势项，列表中的每一条数据
data class TrendItem(
    val topicId: String,
    val sourceId: String,
    val title: String?,
    val contentPreview: String?,
    val rank: Int?, // Optional ranking
    val hotness: String?, // e.g., "34.5k views"
    val channel: String?, // e.g., "综合版1"
    val author: String?,
    val isNew: Boolean = false,
    val payload: Map<String, Any> = emptyMap(), // For source-specific data
    val receiveDate: Long = 0L, // For realtime sorting
) {
    /**
     * Topic id when this item belongs to an aggregation hub (e.g. Tieba 话题)
     * rather than being a thread. Null means「open as thread」.
     */
    val aggregateTopicId: String?
        get() = payload[TrendPayload.TOPIC_HUB_ID] as? String

    val aggregateTopicName: String?
        get() = payload[TrendPayload.TOPIC_HUB_NAME] as? String
}

/** Well-known [TrendItem.payload] keys shared by sources and the trend UI. */
object TrendPayload {
    /** Marks the item as a topic aggregation entry; value is the hub id. */
    const val TOPIC_HUB_ID = "topicHubId"
    const val TOPIC_HUB_NAME = "topicHubName"
    const val CHANNEL_ID = "channelId"
    const val CHANNEL_NAME = "channelName"
}

// 趋势 Tab，用于 UI 上的分类
data class TrendTab(
    val id: String, // Unique ID for this tab within its source
    val name: String, // Display name, e.g., "热议"
    val supportsHistory: Boolean = false, // Does this tab support date picking?
    /** Feed-style "not interested" (e.g. Tieba recommend submitDislike). */
    val supportsNotInterested: Boolean = false,
    val payload: Map<String, String> = emptyMap(), // For source-specific parameters
)

// 趋势请求参数
data class TrendParams(
    val dayOffset: Int = 0, // 0 = today, 1 = yesterday...
    val refreshId: Long = 0, // 0 = default/cache, >0 = force refresh version
)
