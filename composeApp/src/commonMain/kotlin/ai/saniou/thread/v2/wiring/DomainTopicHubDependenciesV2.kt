package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import ai.saniou.thread.v2.topichub.TopicHubForumV2
import ai.saniou.thread.v2.topichub.TopicHubThreadV2
import ai.saniou.thread.v2.topichub.TopicHubUnsupportedExceptionV2
import ai.saniou.thread.v2.topichub.TopicHubV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CancellationException

/**
 * Production adapter from `TopicHubRepository` to the topic-hub port. The
 * capability and the registered connector are both checked before the read so a
 * source without a hub shows the honest unsupported page rather than a generic
 * connector failure.
 */
class DomainTopicHubDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val topicHubRepository: TopicHubRepository,
    private val registry: ConnectorRegistry? = null,
    private val onOpenThread: (sourceId: String, topicId: String) -> Unit = { _, _ -> },
    private val onOpenForum: (sourceId: String, channelId: String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long = { currentTimeMs() },
) : TopicHubDependenciesV2 {

    override suspend fun load(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<TopicHubV2?> = try {
        val source = sourceRepository.getSource(sourceId)
            ?: throw TopicHubUnsupportedExceptionV2("未知来源：$sourceId")
        if (!source.capabilities.supportsTopicHub) {
            throw TopicHubUnsupportedExceptionV2("该来源不支持话题聚合")
        }
        if (registry != null && registry.topicHub(sourceId) == null) {
            throw TopicHubUnsupportedExceptionV2("该来源未接入话题聚合连接器")
        }
        val hub = topicHubRepository.getTopicHub(sourceId, topicId, topicName).getOrThrow()
        Result.success(hub.toTopicHubV2(nowMs()))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override fun openThread(sourceId: String, topicId: String) =
        onOpenThread(sourceId, topicId)

    override fun openForum(sourceId: String, channelId: String) =
        onOpenForum(sourceId, channelId)
}

@OptIn(ExperimentalTime::class)
internal fun TopicHub.toTopicHubV2(nowMs: Long): TopicHubV2 = TopicHubV2(
    id = id,
    name = name,
    description = description,
    discussCount = discussCount,
    imageUrl = imageUrl?.takeIf { it.isNotBlank() },
    relatedThreads = relatedThreads.map { it.toTopicHubThreadV2(nowMs) },
    relatedForums = relatedForums.map { it.toTopicHubForumV2() },
    hasMore = hasMore,
)

@OptIn(ExperimentalTime::class)
private fun Topic.toTopicHubThreadV2(nowMs: Long): TopicHubThreadV2 = TopicHubThreadV2(
    topicId = id,
    title = title.orEmpty().ifBlank { summary.orEmpty() },
    excerpt = summary?.takeIf { it.isNotBlank() } ?: content.take(160),
    channelName = channelName,
    authorName = author.name,
    replyCount = commentCount,
    timeLabel = createdAt.toEpochMilliseconds()
        .takeIf { it > 0L }
        ?.let { relativeTimeLabelV2(nowMs, it) },
    imageUrl = images.firstOrNull()?.thumbnailUrl ?: images.firstOrNull()?.originalUrl,
)

private fun Channel.toTopicHubForumV2(): TopicHubForumV2 = TopicHubForumV2(
    channelId = id,
    name = displayName?.takeIf { it.isNotBlank() } ?: name,
    description = descriptionText ?: description,
    topicCount = topicCount,
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
