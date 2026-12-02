package ai.saniou.thread.domain.model.forum

/**
 * Topic aggregation hub (话题聚合) — a topic name/description plus the threads
 * aggregated under it. Distinct from [Topic]: the hub is a grouping, and its id
 * is a topic id, not a thread id.
 */
data class TopicHub(
    val id: String,
    val name: String,
    val description: String = "",
    val discussCount: Long? = null,
    val imageUrl: String? = null,
    val relatedThreads: List<Topic> = emptyList(),
    val relatedForums: List<Channel> = emptyList(),
    val hasMore: Boolean = false,
)
