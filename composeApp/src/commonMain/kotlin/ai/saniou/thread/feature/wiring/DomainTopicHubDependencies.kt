package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub as DomainTopicHub
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.topichub.TopicHubDependencies
import ai.saniou.thread.feature.topichub.TopicHubForum
import ai.saniou.thread.feature.topichub.TopicHubThread
import ai.saniou.thread.feature.topichub.TopicHubUnsupportedException
import ai.saniou.thread.feature.topichub.TopicHub
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CancellationException

/**
 * Production adapter from `TopicHubRepository` to the topic-hub port. The
 * capability and the registered connector are both checked before the read so a
 * source without a hub shows the honest unsupported page rather than a generic
 * connector failure.
 */
class DomainTopicHubDependencies(
    private val sourceRepository: SourceRepository,
    private val topicHubRepository: TopicHubRepository,
    private val registry: ConnectorRegistry? = null,
    private val onOpenThread: (sourceId: String, topicId: String) -> Unit = { _, _ -> },
    private val onOpenForum: (sourceId: String, channelId: String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long = { currentTimeMs() },
) : TopicHubDependencies {

    override suspend fun load(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<TopicHub?> = try {
        val source = sourceRepository.getSource(sourceId)
            ?: throw TopicHubUnsupportedException("未知来源：$sourceId")
        if (!source.capabilities.supportsTopicHub) {
            throw TopicHubUnsupportedException("该来源不支持话题聚合")
        }
        if (registry != null && registry.topicHub(sourceId) == null) {
            throw TopicHubUnsupportedException("该来源未接入话题聚合连接器")
        }
        val hub = topicHubRepository.getTopicHub(sourceId, topicId, topicName).getOrThrow()
        Result.success(hub.toTopicHub(nowMs()))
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
internal fun DomainTopicHub.toTopicHub(nowMs: Long): TopicHub = TopicHub(
    id = id,
    name = name,
    description = description,
    discussCount = discussCount,
    imageUrl = imageUrl?.takeIf { it.isNotBlank() },
    relatedThreads = relatedThreads.map { it.toTopicHubThread(nowMs) },
    relatedForums = relatedForums.map { it.toTopicHubForum() },
    hasMore = hasMore,
)

@OptIn(ExperimentalTime::class)
private fun Topic.toTopicHubThread(nowMs: Long): TopicHubThread = TopicHubThread(
    topicId = id,
    title = title.orEmpty().ifBlank { summary.orEmpty() },
    excerpt = summary?.takeIf { it.isNotBlank() } ?: content.take(160),
    channelName = channelName,
    authorName = author.name,
    replyCount = commentCount,
    timeLabel = createdAt.toEpochMilliseconds()
        .takeIf { it > 0L }
        ?.let { relativeTimeLabel(nowMs, it) },
    imageUrl = images.firstOrNull()?.thumbnailUrl ?: images.firstOrNull()?.originalUrl,
)

private fun Channel.toTopicHubForum(): TopicHubForum = TopicHubForum(
    channelId = id,
    name = displayName?.takeIf { it.isNotBlank() } ?: name,
    description = descriptionText ?: description,
    topicCount = topicCount,
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
