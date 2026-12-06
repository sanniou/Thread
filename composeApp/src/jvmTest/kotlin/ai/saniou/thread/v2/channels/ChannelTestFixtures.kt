package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.paging.PageToken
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
            nextToken = PageToken("2"),
        ),
        ChannelTopicPageV2(
            items = listOf(testChannelTopic("t3", "第三页主题")),
            nextToken = null,
        ),
    ),
    "1" to listOf(
        ChannelTopicPageV2(items = listOf(testChannelTopic("g1", "综合版主题"))),
    ),
    "tl" to listOf(
        ChannelTopicPageV2(items = listOf(testChannelTopic("tl1", "时间线主题"))),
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

/** A complete connector payload with real-looking values for detail-sheet tests. */
val testForumDetail = ChannelDetailV2(
    channelId = "2",
    forumName = "tech",
    displayName = "技术吧",
    avatarUrl = "https://nmb.test/forum/tech/avatar.png",
    intro = "讨论工程实践与工具链。",
    memberCount = 12_400,
    threadCount = 3_240,
    postCount = 98_700,
    isFollowed = true,
    level = 7,
    levelName = "核心会员",
    members = listOf(
        ChannelMemberV2(
            userId = "u1",
            name = "阿岛",
            avatarUrl = "https://nmb.test/u1.png",
            level = 12,
        ),
        ChannelMemberV2(userId = "u2", name = "小K"),
    ),
    threads = listOf(
        testChannelTopic("hot1", "Compose 桌面端布局复盘"),
        testChannelTopic("hot2", "Kotlin 协程调试笔记"),
    ),
)

class FakeChannelDependencies(
    private val channels: List<ChannelItemV2> = testChannels,
    private val topicPages: Map<String, List<ChannelTopicPageV2>> = testTopicPages,
    private val source: ChannelSourceV2 = testChannelSource,
    private val forumDetails: Map<String, ChannelDetailV2> = emptyMap(),
    var topicHubsResult: Result<List<ChannelTopicHubV2>> = Result.success(emptyList()),
) : ChannelDependenciesV2 {
    val topicRequests = mutableListOf<Triple<String, String, PageToken?>>()
    val detailRequests = mutableListOf<Pair<String, String>>()
    val openedThreads = mutableListOf<ChannelTopicV2>()
    val openedTopicHubs = mutableListOf<ChannelTopicHubV2>()
    val followRequests = mutableListOf<Triple<String, String, Boolean>>()
    val searchRequests = mutableListOf<Pair<String, PageToken?>>()

    /** When set, [forumDetail] returns this instead of [forumDetails]. */
    var forumDetailResult: Result<ChannelDetailV2?>? = null
    var followResult: Result<Unit> = Result.success(Unit)

    override suspend fun sources(): List<ChannelSourceV2> = listOf(source)

    override fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>> = flowOf(channels)

    override suspend fun refreshChannels(sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun forumDetail(
        sourceId: String,
        channelId: String,
    ): Result<ChannelDetailV2?> {
        detailRequests += sourceId to channelId
        forumDetailResult?.let { return it }
        return Result.success(forumDetails[channelId])
    }

    /** In-forum search pages keyed by query; unset queries answer an honest failure. */
    var searchPages: Map<String, List<ChannelTopicPageV2>> = emptyMap()

    override suspend fun searchChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
        token: PageToken?,
    ): Result<ChannelTopicPageV2> {
        searchRequests += query to token
        val pages = searchPages[query]
            ?: return Result.failure(UnsupportedOperationException("来源 $sourceId 不支持吧内搜索"))
        val index = if (token == null) 0 else 1
        return Result.success(pages.getOrElse(index) { ChannelTopicPageV2(emptyList()) })
    }

    override fun openThread(topic: ChannelTopicV2) {
        openedThreads += topic
    }

    override fun openTopicHub(hub: ChannelTopicHubV2) {
        openedTopicHubs += hub
    }

    override suspend fun setChannelFollow(
        sourceId: String,
        channelId: String,
        channelName: String,
        follow: Boolean,
    ): Result<Unit> {
        followRequests += Triple(channelId, channelName, follow)
        return followResult
    }

    override suspend fun topicHubs(sourceId: String): Result<List<ChannelTopicHubV2>> =
        topicHubsResult

    override suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        token: PageToken?,
    ): Result<ChannelTopicPageV2> {
        topicRequests += Triple(sourceId, channelId, token)
        val pages = topicPages[channelId].orEmpty()
        val index = token?.value?.toIntOrNull()?.minus(1) ?: 0
        return Result.success(pages.getOrElse(index) { ChannelTopicPageV2(emptyList()) })
    }
}
