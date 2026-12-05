package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.TopicDetailBean
import ai.saniou.thread.data.source.tieba.remote.AppHybridTiebaApi
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.source.TopicHubConnector
import kotlin.time.Instant

/**
 * Topic aggregation hub via the App-hybrid `topicDetail` endpoint.
 *
 * Tieba trend「话题」items carry a topic id, not a thread id; opening them as a
 * thread only worked by accident and usually failed. This connector loads the
 * topic name/description plus its aggregated thread list.
 */
class TiebaTopicHubService(
    private val api: AppHybridTiebaApi,
) : TopicHubConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    override suspend fun getTopicHub(topicId: String, topicName: String): Result<TopicHub> = runCatching {
        val response = api.topicDetail(
            topicId = topicId,
            topicName = topicName.ifBlank { topicId },
            page = FIRST_PAGE,
            pageSize = PAGE_SIZE,
        )
        response.ensureOk()
        mapTopicDetailBean(response, topicId)
    }

    private companion object {
        const val FIRST_PAGE = 1
        const val PAGE_SIZE = 10
    }
}

internal fun TopicDetailBean.ensureOk() {
    if (errorCode != 0) {
        throw IllegalStateException(
            errorMsg.takeIf(String::isNotBlank) ?: "贴吧话题加载失败 ($errorCode)",
        )
    }
}

private const val HUB_GROUP_ID = "tieba_topic"

internal fun mapTopicDetailBean(bean: TopicDetailBean, fallbackTopicId: String): TopicHub {
    val data = bean.data
    val info = data?.topicInfo
    val id = info?.topicId?.takeIf(String::isNotBlank) ?: fallbackTopicId
    val name = info?.topicName?.takeIf(String::isNotBlank) ?: fallbackTopicId
    return TopicHub(
        id = id,
        name = name,
        description = info?.topicDesc?.takeIf(String::isNotBlank) ?: "",
        discussCount = info?.discussNum?.toLongOrNull(),
        imageUrl = info?.topicImage?.takeIf(String::isNotBlank),
        relatedThreads = data?.relateThread?.threadList.orEmpty()
            .map { it.toTopic(channelFallback = name) }
            .distinctBy { it.id },
        relatedForums = data?.relateForum.orEmpty()
            .map { it.toChannel() }
            .distinctBy { it.id },
        hasMore = data?.hasMore == true,
    )
}

private fun TopicDetailBean.ThreadBean.toTopic(channelFallback: String): Topic {
    val info = threadInfo
    val body = info.abstractText.ifBlank { info.title }
    val images = info.media.mapNotNull { media ->
        val url = media.bigPic.takeIf(String::isNotBlank)
            ?: media.waterPic.takeIf(String::isNotBlank)
            ?: media.smallPic.takeIf(String::isNotBlank)
            ?: return@mapNotNull null
        Image(
            originalUrl = url,
            thumbnailUrl = media.smallPic.takeIf(String::isNotBlank) ?: url,
            name = null,
            extension = null,
            width = media.width.toIntOrNull(),
            height = media.height.toIntOrNull(),
        )
    }
    val threadId = info.threadId.takeIf { it > 0 } ?: info.id
    return Topic(
        id = threadId.toString(),
        channelId = info.forumId.takeIf { it > 0 }?.toString().orEmpty(),
        channelName = info.forumName.takeIf(String::isNotBlank) ?: channelFallback,
        title = info.title.takeIf(String::isNotBlank),
        content = body,
        summary = body.takeIf(String::isNotBlank),
        author = Author(
            id = info.userId.takeIf { it > 0 }?.toString() ?: "0",
            name = "贴吧用户",
            avatar = null,
            sourceName = TiebaMapper.SOURCE_NAME,
        ),
        createdAt = Instant.fromEpochSeconds(info.createTime.coerceAtLeast(0)),
        commentCount = info.replyNum.coerceAtLeast(0),
        agreeCount = info.agreeNum.coerceAtLeast(0),
        images = images,
        sourceId = TiebaMapper.SOURCE_ID,
        sourceName = TiebaMapper.SOURCE_NAME,
        sourceUrl = "https://tieba.baidu.com/p/$threadId",
    )
}

private fun TopicDetailBean.RelateForumBean.toChannel(): Channel = Channel(
    id = forumId.toString(),
    name = forumName,
    displayName = forumName.takeIf(String::isNotBlank),
    description = desc,
    descriptionText = desc,
    groupId = HUB_GROUP_ID,
    groupName = "相关吧",
    sourceName = TiebaMapper.SOURCE_NAME,
    sourceId = TiebaMapper.SOURCE_ID,
    sort = 0,
    topicCount = threadNum.coerceAtLeast(0),
    postCount = postNum.coerceAtLeast(0),
    autoDelete = null,
    logoUrl = avatar.takeIf(String::isNotBlank),
    icon = "font-awesome:fa-comments",
)
