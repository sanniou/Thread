package ai.saniou.thread.feature.topichub

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/** One aggregated thread row; every field comes from the connector payload. */
@Immutable
data class TopicHubThread(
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
data class TopicHubForum(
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
    val relatedThreads: List<TopicHubThread> = emptyList(),
    val relatedForums: List<TopicHubForum> = emptyList(),
    val hasMore: Boolean = false,
)

enum class TopicHubPhase { Loading, Ready, Error, Unsupported }

/** The single immutable state of the topic hub page. */
@Immutable
data class TopicHubState(
    val sourceId: String,
    val topicId: String,
    val topicName: String = "",
    val phase: TopicHubPhase = TopicHubPhase.Loading,
    val hub: TopicHubV2? = null,
    val error: String? = null,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    val title: String
        get() = hub?.name?.takeIf { it.isNotBlank() }
            ?: topicName.takeIf { it.isNotBlank() }
            ?: "话题聚合"

    val isEmpty: Boolean
        get() = phase == TopicHubPhase.Ready && hub == null
}

sealed interface TopicHubEvent {
    data object Load : TopicHubEvent
    data object Retry : TopicHubEvent
    data class Loaded(val hub: TopicHubV2?) : TopicHubEvent
    data class Failed(val message: String) : TopicHubEvent
    data object Unsupported : TopicHubEvent
    data class OpenThread(val topicId: String) : TopicHubEvent
    data class OpenForum(val channelId: String) : TopicHubEvent
}

sealed interface TopicHubEffect {
    data class Load(
        val sourceId: String,
        val topicId: String,
        val topicName: String,
    ) : TopicHubEffect

    data class OpenThread(val sourceId: String, val topicId: String) : TopicHubEffect

    data class OpenForum(val sourceId: String, val channelId: String) : TopicHubEffect
}

@Immutable
data class TopicHubReduction(
    val state: TopicHubState,
    val effects: List<TopicHubEffect> = emptyList(),
)
