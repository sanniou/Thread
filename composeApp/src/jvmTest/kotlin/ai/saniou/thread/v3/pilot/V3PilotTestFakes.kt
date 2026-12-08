package ai.saniou.thread.v3.pilot

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import ai.saniou.thread.v2.channels.ChannelTopicPageV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.PostQuoteV2
import ai.saniou.thread.v2.thread.ThreadPollOptionV2
import ai.saniou.thread.v2.thread.ThreadPollV2
import ai.saniou.thread.v2.thread.ReplyDraftV2
import ai.saniou.thread.v2.thread.SetLikeV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** One real-shaped source for the pilot tests. */
internal val v3TestSource = ChannelSourceV2(
    id = "nmb",
    name = "A岛",
    accent = ThreadSourceV2.Nmbxd,
    capabilities = SourceCapabilities(supportsChannelCatalog = true),
    // The sort row only renders for a source whose connector honours a topic order.
    supportsChannelSort = true,
    // The in-forum search field only renders for a source that declared a search endpoint.
    supportsInChannelSearch = true,
)

internal val v3TestChannel = ChannelItemV2(
    id = "c1",
    name = "综合版",
    groupId = "g1",
    groupName = "综合",
    description = "闲聊与日常",
    topicCount = 120,
    postCount = 860,
    color = "#3B6CF6",
    emoji = "🦉",
)

internal fun v3TestTopic(id: String, title: String) = ChannelTopicV2(
    topicId = id,
    feed = FeedItemV2(
        id = "nmb:$id",
        sourceId = "nmb",
        sourceName = "A岛",
        channelName = "综合版",
        title = title,
        excerpt = "摘要：$title",
        authorName = "阿岛",
        replyCount = 2,
        timeLabel = "2 小时前",
        tags = listOf("讨论"),
    ),
)

internal fun v3TestTopicPage(
    topics: List<ChannelTopicV2> = listOf(v3TestTopic("t1", "真实主题标题")),
    nextToken: PageToken? = null,
) = ChannelTopicPageV2(items = topics, nextToken = nextToken, totalItems = topics.size.toLong())

/**
 * Channel port double. It records every topic read so a test can assert that selecting a
 * channel reached the real loader, and it can fail either read on demand.
 */
internal class V3PilotChannelDependencies(
    private val channels: List<ChannelItemV2> = listOf(v3TestChannel),
    private val pages: Map<String, List<ChannelTopicPageV2>> = mapOf("c1" to listOf(v3TestTopicPage())),
    private val source: ChannelSourceV2 = v3TestSource,
    var catalogError: String? = null,
    var topicsError: String? = null,
) : ChannelDependenciesV2 {
    val topicRequests = mutableListOf<Triple<String, String, PageToken?>>()
    val sortRequests = mutableListOf<ChannelTopicSort?>()

    /** The sort chip is optimistic, so the save must succeed or the page re-reads the default. */
    override suspend fun saveChannelSort(
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun sources(): List<ChannelSourceV2> = listOf(source)

    override fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>> = flowOf(channels)

    override suspend fun refreshChannels(sourceId: String): Result<Unit> =
        catalogError?.let { Result.failure(IllegalStateException(it)) } ?: Result.success(Unit)

    override suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        token: PageToken?,
        sort: ai.saniou.thread.domain.source.ChannelTopicSort?,
        classifyId: String?,
    ): Result<ChannelTopicPageV2> {
        topicRequests += Triple(sourceId, channelId, token)
        sortRequests += sort
        topicsError?.let { return Result.failure(IllegalStateException(it)) }
        val channelPages = pages[channelId].orEmpty()
        val index = token?.value?.toIntOrNull()?.minus(1) ?: 0
        return Result.success(channelPages.getOrElse(index) { ChannelTopicPageV2(emptyList()) })
    }
}

/** A page with a real original floor and one reply, in the shape the v2 reader expects. */
internal fun v3TestThreadPage(topicId: String = "t1", postCount: Int = 2): ThreadPageDataV2 = ThreadPageDataV2(
    header = ThreadHeaderV2(
        topicId = topicId,
        sourceId = "nmb",
        sourceName = "A岛",
        accent = ThreadSourceV2.Nmbxd,
        channelId = "c1",
        channelName = "综合版",
        title = "真实主题标题",
        authorName = "阿岛",
        replyCount = (postCount - 1).toLong(),
        lastReplyLabel = "1 小时前",
        tags = listOf("讨论"),
    ),
    capabilities = SourceCapabilities(
        supportsReplies = true,
        hasUpvote = true,
        hasJumpPage = true,
        // A declared ceiling is what makes the dock print a character count.
        maxPostLength = 500,
    ),
    posts = v3TestFloors(topicId = topicId, postCount = postCount),
    totalItems = postCount.toLong(),
)

/** Floors 1..[postCount]: a real original plus replies with their own bodies and times. */
internal fun v3TestFloors(topicId: String = "t1", postCount: Int = 2): List<ThreadPostV2> {
    val floors = buildList {
        add(
            ThreadPostV2(
                id = "op-$topicId",
                topicId = topicId,
                kind = PostKindV2.Original,
                floor = 1,
                authorName = "阿岛",
                timeLabel = "3 小时前",
                body = "这是楼主的第一层正文，长度足够验证 68 字符的阅读行宽。",
                likeCount = 2,
                // Real payload shapes so the screenshot proves the blocks render, not just text.
                poll = v3TestPoll(),
                quote = v3TestQuote(),
            ),
        )
        for (floor in 2..postCount) {
            add(
                ThreadPostV2(
                    id = "$topicId-r$floor",
                    topicId = topicId,
                    kind = PostKindV2.Reply,
                    floor = floor.toLong(),
                    authorName = "岛友",
                    timeLabel = "1 小时前",
                    body = if (floor == 2) "这是第一层回复。" else "第 $floor 楼正文。",
                ),
            )
        }
    }
    return floors
}

/** A closed multi-option poll with real percentages, as a server payload would carry it. */
internal fun v3TestPoll() = ThreadPollV2(
    name = "poll-1",
    question = "你更喜欢哪款邮件工具？",
    options = listOf(
        ThreadPollOptionV2(id = "1", label = "Thunderbird", percent = 68f, votes = 87),
        ThreadPollOptionV2(id = "2", label = "Evolution", percent = 22f, votes = 28),
        ThreadPollOptionV2(id = "3", label = "其他", percent = 10f, votes = 13),
    ),
    totalVotes = 128,
    closed = true,
    voted = true,
    votedOptionIds = setOf("1"),
)

/** A quoted floor reference, the shape NMB `>>No.x` and Discourse quote blocks produce. */
internal fun v3TestQuote() = PostQuoteV2(
    postId = "t1-r9",
    authorName = "岛友",
    excerpt = "我用的是 Thunderbird，稳定可靠，支持多账号。",
    floor = 9,
)

/**
 * Feed port double: records the real aggregate reads and read writes.
 *
 * [loadGate] keeps the initial read suspended, which is the only way to assert the skeleton
 * state without inventing a delay in production code.
 */
internal class V3PilotFeedDependencies(
    var sources: List<FeedSourceV2> = listOf(v3TestFeedSource),
    var page: (FeedQueryV2, Boolean) -> Result<FeedPageDataV2> = { _, _ ->
        Result.success(v3TestFeedPage())
    },
) : FeedDependenciesV2 {
    val loads = mutableListOf<V3FeedLoadCall>()
    val reads = mutableListOf<Pair<String, Boolean>>()
    var loadGate: CompletableDeferred<Unit>? = null

    override suspend fun sources(): List<FeedSourceV2> = sources

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        load(query, append = false)

    override suspend fun load(query: FeedQueryV2, append: Boolean): Result<FeedPageDataV2> {
        loads += V3FeedLoadCall(query = query, append = append)
        loadGate?.await()
        return page(query, append)
    }

    override suspend fun setRead(item: FeedItemV2, read: Boolean): Result<Unit> {
        reads += item.id to read
        return Result.success(Unit)
    }
}

/** One recorded `FeedDependenciesV2.load` call, query and paging direction included. */
internal data class V3FeedLoadCall(val query: FeedQueryV2, val append: Boolean)

internal val v3TestFeedSource = FeedSourceV2(
    id = "nmb",
    name = "A岛",
    accent = ThreadSourceV2.Nmbxd,
    capabilities = SourceCapabilities(
        feed = FeedCapabilities(
            filters = setOf(FeedFilter.LATEST, FeedFilter.NEW, FeedFilter.HOT),
        ),
    ),
)

/** A second source that declares fewer filters, so an aggregate read has a real restriction. */
internal val v3TestFeedSecondSource = FeedSourceV2(
    id = "tieba",
    name = "贴吧",
    accent = ThreadSourceV2.Tieba,
    capabilities = SourceCapabilities(
        feed = FeedCapabilities(filters = setOf(FeedFilter.LATEST, FeedFilter.NEW)),
    ),
)

internal fun v3TestFeedItem(
    id: String = "t1",
    title: String = "信息流里的真实主题",
    unread: Boolean = true,
    saved: Boolean = false,
    replyCountKnown: Boolean = true,
) = FeedItemV2(
    id = "nmb:$id",
    sourceId = "nmb",
    sourceName = "A岛",
    channelName = "综合版",
    title = title,
    excerpt = "摘要：$title",
    authorName = "阿岛",
    replyCount = 12,
    replyCountKnown = replyCountKnown,
    // A trend row carries heat instead of a count; the row must print this, not “0 回复”.
    hotLabel = if (replyCountKnown) null else "热度 8",
    timeLabel = "2 小时前",
    unread = unread,
    saved = saved,
)

internal fun v3TestFeedPage(
    items: List<FeedItemV2> = listOf(v3TestFeedItem()),
    hasMore: Boolean = false,
    failures: List<FeedSourceFailureV2> = emptyList(),
) = FeedPageDataV2(items = items, hasMore = hasMore, failures = failures)

/** A five-row list with every row state the screenshot and smoke tests need. */
internal fun v3TestFeedRows(): List<FeedItemV2> = listOf(
    v3TestFeedItem("t1", "信息流里的真实主题"),
    v3TestFeedItem("t2", "第二个主题：已读并收藏", unread = false, saved = true),
    v3TestFeedItem("t3", "没有回复数的榜单条目", replyCountKnown = false),
    v3TestFeedItem("t4", "第四个主题：也读数过", unread = false),
    v3TestFeedItem("t5", "第五个主题：刚发布"),
)

/**
 * Thread port double: records the real `loadThread` request, the posted reply and the
 * like call, so the test asserts on dependencies rather than pixels.
 */
internal class V3PilotThreadDependencies(    var page: (ThreadRequestV2) -> Result<ThreadPageDataV2> = { request ->
        Result.success(v3TestThreadPage(request.topicId))
    },
) : ThreadDependenciesV2 {
    val requests = mutableListOf<ThreadRequestV2>()
    val replies = mutableListOf<ReplyDraftV2>()
    val likes = mutableListOf<SetLikeV2>()

    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> {
        requests += request
        return page(request)
    }

    override suspend fun sendReply(draft: ReplyDraftV2): Result<ThreadPostV2?> {
        replies += draft
        return Result.success(
            ThreadPostV2(
                id = "sent-${replies.size}",
                topicId = draft.topicId,
                kind = PostKindV2.Reply,
                floor = 3,
                authorName = "我",
                body = draft.text,
            ),
        )
    }

    override suspend fun setPostLiked(request: SetLikeV2): Result<Long?> {
        likes += request
        return Result.success(3)
    }

    override suspend fun loadDraft(topicId: String): String? = null
}
