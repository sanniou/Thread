package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.ForumRuleItem
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelNotifyLevelOption
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelRosterMember
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelSignResult
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.feature.feed.FeedItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Test-only channel catalog and fake port. This intentionally lives in `jvmTest`:
 * production must never ship preview rows for Channels.
 */
val testChannelSource = ChannelSource(
    id = "nmb",
    name = "A岛",
    accent = ThreadSource.Nmbxd,
)

val testChannels: List<ChannelItem> = listOf(
    ChannelItem(
        id = "1",
        name = "综合版",
        groupId = "g1",
        groupName = "综合",
        description = "闲聊与日常",
        topicCount = 120,
        postCount = 860,
    ),
    ChannelItem(
        id = "2",
        name = "技术版",
        groupId = "g2",
        groupName = "技术",
        description = "工程与工具",
        topicCount = 42,
        postCount = 310,
        children = listOf(
            ChannelItem(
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
    ChannelItem(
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

val testTopicPages: Map<String, List<ChannelTopicPage>> = mapOf(
    "2" to listOf(
        ChannelTopicPage(
            items = listOf(
                testChannelTopic("t1", "Compose 布局怎么选", pinned = true),
                testChannelTopic("t2", "Kotlin 协程调度"),
            ),
            nextToken = PageToken("2"),
        ),
        ChannelTopicPage(
            items = listOf(testChannelTopic("t3", "第三页主题")),
            nextToken = null,
        ),
    ),
    "1" to listOf(
        ChannelTopicPage(items = listOf(testChannelTopic("g1", "综合版主题"))),
    ),
    "tl" to listOf(
        ChannelTopicPage(items = listOf(testChannelTopic("tl1", "时间线主题"))),
    ),
)

fun testChannelTopic(
    id: String,
    title: String,
    pinned: Boolean = false,
): ChannelTopic = ChannelTopic(
    topicId = id,
    pinned = pinned,
    feed = FeedItem(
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
val testForumDetail = ChannelDetail(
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
        ChannelMember(
            userId = "u1",
            name = "阿岛",
            avatarUrl = "https://nmb.test/u1.png",
            level = 12,
        ),
        ChannelMember(userId = "u2", name = "小K"),
    ),
    threads = listOf(
        testChannelTopic("hot1", "Compose 桌面端布局复盘"),
        testChannelTopic("hot2", "Kotlin 协程调试笔记"),
    ),
)

val testForumRules = ForumRuleDetail(
    channelId = "2",
    title = "技术版吧规",
    preface = "先看吧规再发帖。",
    publishTime = "2026-01-02",
    rules = listOf(ForumRuleItem(title = "禁止广告", content = "广告一律删除。")),
)

val testNotifyLevel = ChannelNotifyLevel(
    currentId = 2,
    options = listOf(
        ChannelNotifyLevelOption(1, "常规", "只通知提及"),
        ChannelNotifyLevelOption(2, "追踪", "新主题进未读"),
        ChannelNotifyLevelOption(3, "关注", "主题和回复都通知"),
        ChannelNotifyLevelOption(0, "静音", "不通知"),
    ),
)

val testRoster = ChannelRoster(
    members = listOf(
        ChannelRosterMember(userId = "u1", name = "吧主甲", roleName = "吧主", level = 9),
        ChannelRosterMember(userId = "u2", name = "小吧乙", roleName = "小吧主", level = 4),
    ),
    totalStaff = 2,
)

class FakeChannelDependencies(
    private val channels: List<ChannelItem> = testChannels,
    private val topicPages: Map<String, List<ChannelTopicPage>> = testTopicPages,
    private val source: ChannelSource = testChannelSource,
    private val forumDetails: Map<String, ChannelDetail> = emptyMap(),
    var topicHubsResult: Result<List<ChannelTopicHub>> = Result.success(emptyList()),
) : ChannelDependencies {
    val topicRequests = mutableListOf<Triple<String, String, PageToken?>>()
    val detailRequests = mutableListOf<Pair<String, String>>()
    val openedThreads = mutableListOf<ChannelTopic>()
    val openedTopicHubs = mutableListOf<ChannelTopicHub>()
    val followRequests = mutableListOf<Triple<String, String, Boolean>>()
    val searchRequests = mutableListOf<Pair<String, PageToken?>>()
    val topicFilterRequests =
        mutableListOf<Triple<String, ChannelTopicSort?, String?>>()
    val sortSaves = mutableListOf<Triple<String, String, ChannelTopicSort>>()
    val pinSaves = mutableListOf<Triple<String, String, Boolean>>()
    val favoriteSaves = mutableListOf<Triple<String, String, Boolean>>()
    val favoriteMoves = mutableListOf<Triple<String, String, Boolean>>()
    val rulesRequests = mutableListOf<Pair<String, String>>()
    val signRequests = mutableListOf<Triple<String, String, String>>()
    val batchRequests = mutableListOf<Pair<String, Boolean>>()
    val notifyRequests = mutableListOf<Pair<String, String>>()
    val notifySaves = mutableListOf<Triple<String, String, Int>>()
    val rosterRequests = mutableListOf<Pair<String, String>>()
    val shares = mutableListOf<Pair<String, String>>()

    var preferences: ChannelPreferences = ChannelPreferences()
    var rulesResult: Result<ForumRuleDetail> = Result.success(testForumRules)
    var signResult: Result<ChannelSignResult> = Result.success(ChannelSignResult(streakDays = 6))
    var batchResult: Result<ChannelSignBatchResult> =
        Result.success(ChannelSignBatchResult(signed = 2, failed = 1, total = 3))
    var batchProgress: List<ChannelSignProgress> = emptyList()
    var notifyResult: Result<ChannelNotifyLevel> = Result.success(testNotifyLevel)
    var notifySaveResult: Result<Unit> = Result.success(Unit)
    var rosterResult: Result<ChannelRoster> = Result.success(testRoster)

    /** When failing, both local preference writes answer it and leave the stored set alone. */
    var saveResult: Result<Unit> = Result.success(Unit)

    /** What the platform share surface answers; the store must render the failure message. */
    var shareResult: Result<Unit> = Result.success(Unit)

    /** When set, [forumDetail] returns this instead of [forumDetails]. */
    var forumDetailResult: Result<ChannelDetail?>? = null
    var followResult: Result<Unit> = Result.success(Unit)

    override suspend fun sources(): List<ChannelSource> = listOf(source)

    override fun observeChannels(sourceId: String): Flow<List<ChannelItem>> = flowOf(channels)

    override suspend fun refreshChannels(sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun forumDetail(
        sourceId: String,
        channelId: String,
    ): Result<ChannelDetail?> {
        detailRequests += sourceId to channelId
        forumDetailResult?.let { return it }
        return Result.success(forumDetails[channelId])
    }

    /** In-forum search pages keyed by query; unset queries answer an honest failure. */
    var searchPages: Map<String, List<ChannelTopicPage>> = emptyMap()

    override suspend fun searchChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
        token: PageToken?,
    ): Result<ChannelTopicPage> {
        searchRequests += query to token
        val pages = searchPages[query]
            ?: return Result.failure(UnsupportedOperationException("来源 $sourceId 不支持吧内搜索"))
        val index = if (token == null) 0 else 1
        return Result.success(pages.getOrElse(index) { ChannelTopicPage(emptyList()) })
    }

    override fun openThread(topic: ChannelTopic) {
        openedThreads += topic
    }

    override fun share(title: String, link: String): Result<Unit> {
        shares += title to link
        return shareResult
    }

    override fun openTopicHub(hub: ChannelTopicHub) {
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

    override suspend fun topicHubs(sourceId: String): Result<List<ChannelTopicHub>> =
        topicHubsResult

    override suspend fun channelPreferences(sourceId: String): ChannelPreferences = preferences

    override suspend fun saveChannelSort(
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ): Result<Unit> {
        sortSaves += Triple(sourceId, channelId, sort)
        saveResult.exceptionOrNull()?.let { return saveResult }
        preferences = preferences.copy(sorts = preferences.sorts + (channelId to sort))
        return Result.success(Unit)
    }

    override suspend fun saveChannelPin(
        sourceId: String,
        channelId: String,
        pinned: Boolean,
    ): Result<Unit> {
        pinSaves += Triple(sourceId, channelId, pinned)
        saveResult.exceptionOrNull()?.let { return saveResult }
        preferences = preferences.copy(
            pinnedChannelIds = if (pinned) {
                preferences.pinnedChannelIds + channelId
            } else {
                preferences.pinnedChannelIds - channelId
            },
        )
        return Result.success(Unit)
    }

    override suspend fun saveChannelFavorite(
        sourceId: String,
        channelId: String,
        favorite: Boolean,
    ): Result<Unit> {
        favoriteSaves += Triple(sourceId, channelId, favorite)
        saveResult.exceptionOrNull()?.let { return saveResult }
        preferences = preferences.copy(
            favoriteChannelIds = if (favorite) {
                (preferences.favoriteChannelIds + channelId).distinct()
            } else {
                preferences.favoriteChannelIds - channelId
            },
        )
        return Result.success(Unit)
    }

    override suspend fun moveChannelFavorite(
        sourceId: String,
        channelId: String,
        up: Boolean,
    ): Result<Unit> {
        favoriteMoves += Triple(sourceId, channelId, up)
        saveResult.exceptionOrNull()?.let { return saveResult }
        val current = preferences.favoriteChannelIds.toMutableList()
        val index = current.indexOf(channelId)
        if (index >= 0) {
            val target = if (up) index - 1 else index + 1
            if (target in current.indices) {
                current.add(target, current.removeAt(index))
                preferences = preferences.copy(favoriteChannelIds = current)
            }
        }
        return Result.success(Unit)
    }

    override suspend fun forumRules(
        sourceId: String,
        channelId: String,
    ): Result<ForumRuleDetail> {
        rulesRequests += sourceId to channelId
        return rulesResult
    }

    override suspend fun signChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
    ): Result<ChannelSignResult> {
        signRequests += Triple(sourceId, channelId, channelName)
        return signResult
    }

    override suspend fun signAllChannels(
        sourceId: String,
        slowMode: Boolean,
        onProgress: (ChannelSignProgress) -> Unit,
    ): Result<ChannelSignBatchResult> {
        batchRequests += sourceId to slowMode
        batchProgress.forEach(onProgress)
        return batchResult
    }

    override suspend fun channelNotifyLevel(
        sourceId: String,
        channelId: String,
    ): Result<ChannelNotifyLevel> {
        notifyRequests += sourceId to channelId
        return notifyResult
    }

    override suspend fun saveChannelNotifyLevel(
        sourceId: String,
        channelId: String,
        levelId: Int,
    ): Result<Unit> {
        notifySaves += Triple(sourceId, channelId, levelId)
        return notifySaveResult
    }

    override suspend fun channelRoster(
        sourceId: String,
        channelId: String,
    ): Result<ChannelRoster> {
        rosterRequests += sourceId to channelId
        return rosterResult
    }

    override suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        token: PageToken?,
        sort: ChannelTopicSort?,
        classifyId: String?,
    ): Result<ChannelTopicPage> {
        topicRequests += Triple(sourceId, channelId, token)
        topicFilterRequests += Triple(channelId, sort, classifyId)
        val pages = topicPages[channelId].orEmpty()
        val index = token?.value?.toIntOrNull()?.minus(1) ?: 0
        return Result.success(pages.getOrElse(index) { ChannelTopicPage(emptyList()) })
    }
}
