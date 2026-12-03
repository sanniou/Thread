package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.feed.FeedItemV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Test-only channel catalog and fake port. This intentionally lives in `jvmTest`:
 * production must never ship preview rows for Channels.
 */
val testChannelSource = ChannelSourceV2(
    id = "nmb",
    name = "A岛",
    accent = ThreadSourceV2.Nmbxd,
)

val testChannels: List<ChannelItemV2> = listOf(
    ChannelItemV2(
        id = "1",
        name = "综合版",
        groupId = "g1",
        groupName = "综合",
        description = "闲聊与日常",
        topicCount = 120,
        postCount = 860,
    ),
    ChannelItemV2(
        id = "2",
        name = "技术版",
        groupId = "g2",
        groupName = "技术",
        description = "工程与工具",
        topicCount = 42,
        postCount = 310,
        children = listOf(
            ChannelItemV2(
                id = "2-1",
                name = "Kotlin",
                groupId = "g2",
                groupName = "技术",
                parentId = "2",
                topicCount = 8,
                postCount = 60,
            ),
        ),
    ),
    ChannelItemV2(
        id = "tl",
        name = "时间线",
        displayName = "时间线",
        groupId = "g-tl",
        groupName = "时间线",
        tag = "timeline",
        topicCount = 999,
        postCount = 4_200,
    ),
)

val testTopicPages: Map<String, List<ChannelTopicPageV2>> = mapOf(
    "2" to listOf(
        ChannelTopicPageV2(
            items = listOf(
                testChannelTopic("t1", "Compose 布局怎么选", pinned = true),
                testChannelTopic("t2", "Kotlin 协程调度"),
            ),
            nextCursor = "2",
        ),
        ChannelTopicPageV2(
            items = listOf(testChannelTopic("t3", "第三页主题")),
            nextCursor = null,
        ),
    ),
    "1" to listOf(
        ChannelTopicPageV2(items = listOf(testChannelTopic("g1", "综合版主题")), nextCursor = null),
    ),
    "tl" to listOf(
        ChannelTopicPageV2(items = listOf(testChannelTopic("tl1", "时间线主题")), nextCursor = null),
    ),
)

fun testChannelTopic(
    id: String,
    title: String,
    pinned: Boolean = false,
): ChannelTopicV2 = ChannelTopicV2(
    topicId = id,
    pinned = pinned,
    feed = FeedItemV2(
        id = "nmb:$id",
        sourceId = "nmb",
        sourceName = "A岛",
        channelName = "技术版",
        title = title,
        excerpt = "摘要：$title",
        authorName = "阿岛",
        replyCount = 12,
        timeLabel = "2 小时前",
        tags = listOf("讨论"),
    ),
)

class FakeChannelDependencies(
    private val channels: List<ChannelItemV2> = testChannels,
    private val topicPages: Map<String, List<ChannelTopicPageV2>> = testTopicPages,
) : ChannelDependenciesV2 {
    val topicRequests = mutableListOf<Triple<String, String, String?>>()

    override suspend fun sources(): List<ChannelSourceV2> = listOf(testChannelSource)

    override fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>> = flowOf(channels)

    override suspend fun refreshChannels(sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        cursor: String?,
    ): Result<ChannelTopicPageV2> {
        topicRequests += Triple(sourceId, channelId, cursor)
        val pages = topicPages[channelId].orEmpty()
        val index = cursor?.toIntOrNull()?.minus(1) ?: 0
        return Result.success(pages.getOrElse(index) { ChannelTopicPageV2(emptyList()) })
    }
}
