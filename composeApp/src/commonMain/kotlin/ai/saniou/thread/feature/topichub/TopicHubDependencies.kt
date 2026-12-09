package ai.saniou.thread.feature.topichub

/**
 * Narrow port for the topic aggregation page. The production adapter routes
 * through `TopicHubRepository`, which itself resolves the source's real
 * `TopicHubConnector`; previews and tests supply fakes.
 */
interface TopicHubDependencies {
    suspend fun load(sourceId: String, topicId: String, topicName: String): Result<TopicHubV2?>

    fun openThread(sourceId: String, topicId: String) = Unit

    fun openForum(sourceId: String, channelId: String) = Unit

    object Empty : TopicHubDependencies {
        override suspend fun load(
            sourceId: String,
            topicId: String,
            topicName: String,
        ): Result<TopicHubV2?> = Result.failure(
            TopicHubUnsupportedException("该来源未接入话题聚合"),
        )
    }
}

/** The source has no real topic-hub connector or does not advertise the capability. */
class TopicHubUnsupportedException(
    message: String = "该来源不支持话题聚合",
) : IllegalStateException(message)
