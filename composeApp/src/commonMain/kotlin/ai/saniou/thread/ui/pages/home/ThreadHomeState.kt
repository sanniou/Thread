package ai.saniou.thread.ui.pages.home

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.wiring.displayAuthorName
import ai.saniou.thread.feature.wiring.listHeading

/** Home's two topic reads: the aggregated feed, and the same feed through 热门. */
internal enum class HomeTab(val id: String, val label: String) {
    Recommended("recommended", "推荐"),
    Hot("hot", "热门"),
}

/**
 * One aggregated topic with the capabilities of the source that returned it.
 *
 * The identity fields are resolved once here, at the read boundary, so no home row has to
 * re-check a source id or a placeholder string: an A岛 (NMB) row prints the author hash, draws
 * no initials disc, and an absent title stays empty for the row's own honest fallback.
 */
internal class HomeTopic(
    val topic: Topic,
    val capabilities: SourceCapabilities,
) {
    val title: String
        get() = listHeading(
            topic.title,
            topic.summary?.takeIf { it.isNotBlank() } ?: topic.content,
            capabilities,
        )?.text.orEmpty()
    val authorName: String get() = topic.author.displayAuthorName(capabilities)
    val authorAvatarUrl: String get() = topic.author.avatar.orEmpty()
    val showAuthorAvatar: Boolean get() = capabilities.supportsAuthorAvatars
}

/**
 * One settled topic read; [error] carries the repository's own failure text and [hasMore]
 * carries the repository's own answer about whether a further aggregate page exists.
 */
internal class HomeTopics(
    val topics: List<HomeTopic> = emptyList(),
    val error: String? = null,
    val loading: Boolean = true,
    val hasMore: Boolean = true,
)

/** Turns one repository read into settled state; the failure text is the repository's. */
internal suspend fun readTopics(
    capabilitiesOf: (String) -> SourceCapabilities,
    read: suspend () -> Result<AggregatedFeedPage>,
): HomeTopics = read().fold(
    onSuccess = { page ->
        HomeTopics(
            topics = page.topics.map { topic ->
                HomeTopic(topic = topic, capabilities = capabilitiesOf(topic.sourceId))
            },
            loading = false,
            hasMore = page.hasMore,
        )
    },
    onFailure = { failure ->
        HomeTopics(
            error = failure.message?.takeIf { it.isNotBlank() } ?: "读取失败",
            loading = false,
        )
    },
)
