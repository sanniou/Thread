package ai.saniou.thread.v2.topichub

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/** One aggregated thread row; every field comes from the connector payload. */
@Immutable
data class TopicHubThreadV2(
    val topicId: String,
    val title: String,
    val excerpt: String = "",
    val channelName: String = "",
    val authorName: String = "",
    val replyCount: Long? = null,
    val timeLabel: String? = null,
    val imageUrl: String? = null,
)

/** One related forum row; counts stay absent when the connector omitted them. */
@Immutable
data class TopicHubForumV2(
    val channelId: String,
    val name: String,
    val description: String = "",
    val topicCount: Long? = null,
)

/** Presentation copy of the domain `TopicHub`. */
@Immutable
data class TopicHubV2(
    val id: String,
    val name: String,
    val description: String = "",
    val discussCount: Long? = null,
    val imageUrl: String? = null,
    val relatedThreads: List<TopicHubThreadV2> = emptyList(),
    val relatedForums: List<TopicHubForumV2> = emptyList(),
    val hasMore: Boolean = false,
)

enum class TopicHubPhaseV2 { Loading, Ready, Error, Unsupported }

/** The single immutable state of the topic hub page. */
@Immutable
data class TopicHubStateV2(
    val sourceId: String,
    val topicId: String,
    val topicName: String = "",
    val phase: TopicHubPhaseV2 = TopicHubPhaseV2.Loading,
    val hub: TopicHubV2? = null,
    val error: String? = null,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    val title: String
        get() = hub?.name?.takeIf { it.isNotBlank() }
            ?: topicName.takeIf { it.isNotBlank() }
            ?: "话题聚合"

    val isEmpty: Boolean
        get() = phase == TopicHubPhaseV2.Ready && hub == null
}

sealed interface TopicHubEventV2 {
    data object Load : TopicHubEventV2
    data object Retry : TopicHubEventV2
    data class Loaded(val hub: TopicHubV2?) : TopicHubEventV2
    data class Failed(val message: String) : TopicHubEventV2
    data object Unsupported : TopicHubEventV2
    data class OpenThread(val topicId: String) : TopicHubEventV2
    data class OpenForum(val channelId: String) : TopicHubEventV2
}

sealed interface TopicHubEffectV2 {
    data class Load(
        val sourceId: String,
        val topicId: String,
        val topicName: String,
    ) : TopicHubEffectV2

    data class OpenThread(val sourceId: String, val topicId: String) : TopicHubEffectV2

    data class OpenForum(val sourceId: String, val channelId: String) : TopicHubEffectV2
}

@Immutable
data class TopicHubReductionV2(
    val state: TopicHubStateV2,
    val effects: List<TopicHubEffectV2> = emptyList(),
)
